package com.abdulrahman.hardsubocr.ui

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.SubFormat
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
        if (uri != null) ed.openFile(uri) { vm.message = it }
    }
    // 3.0.36: a video first, its subtitle after (or a new one made on it)
    val openVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.openVideoOnly(uri)
    }
    AnimatedContent(ed.open, transitionSpec = { Motion.fadeThrough() }, label = "editorOpen") { isOpen ->
        if (isOpen) EditorWorkspace(vm)
        else EditorStart(vm, onOpenFile = { openSrt.launch(SUBTITLE_TYPES) }, onOpenVideo = { openVideo.launch(arrayOf("video/*")) })
    }
}

/** What the subtitle pickers offer: any file (Android does not know .ass and .vtt by type everywhere). */
internal val SUBTITLE_TYPES = arrayOf("application/x-subrip", "text/vtt", "text/x-ssa", "text/plain", "application/octet-stream", "*/*")

// ============================================================================ nothing open

@Composable
private fun EditorStart(vm: MainViewModel, onOpenFile: () -> Unit, onOpenVideo: () -> Unit) {
    val chrome = LocalChrome.current
    val results = vm.outputs().withIndex().filter { it.value.entries.isNotEmpty() }
    Box(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        FoldsBar(list)
        LazyColumn(
            Modifier.widthIn(max = COLUMN_MAX).fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)
        ) {
            item(key = "header") { TabHeader("التحرير", "طابق كل سطر بصورته وعدّله", modifier = Modifier.reveal(0)) }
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
                                Text("${o.name}⁦.srt⁩", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Hint(
                                    "${o.entries.size} مقطع • " + when {
                                        o.imagesDeleted -> "الصور محذوفة"
                                        o.images.isNotEmpty() -> "${o.imageCount.takeIf { it > 0 } ?: ""} صورة".trim()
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
                    Hint("SubRip (‎.srt‎) أو Advanced Sub Station Alpha (‎.ass‎) أو WebVTT (‎.vtt‎)، كما يقرؤها Subtitle Edit. بعد فتحه اربطه بفيديو أو بمجلد صوره («اسم الفيديو_RGBImages»).")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenFile, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(20.dp)); Text("اختيار ملف ترجمة")
                    }
                }
            }
            item(key = "video") {
                SectionCard("البدء بفيديو", "🎬", cardPad.reveal(3)) {
                    Hint("افتح الفيديو أولًا، ثم افتح ترجمته من القائمة ⋮، أو اكتب ترجمة جديدة عليه: «سطر جديد هنا» يضيف سطرًا من موضع الفيديو.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenVideo, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.VideoLink, null, Modifier.size(20.dp)); Text("اختيار فيديو")
                    }
                }
            }
            item(key = "how") {
                SectionCard("كيف تراجع", "🔍", cardPad.reveal(4)) {
                    HowLine("1", "كل سطر فوق صورته: الصورة هي ما كان على الشاشة في وقته، فلا حاجة للفيديو.")
                    HowLine("2", "«للمراجعة» يجمع ما يستحق نظرة: بلا نص، بلا حروف عربية، قصير جدًا، متداخل، أو أكثر من سطرين.")
                    HowLine("3", "دمج وتقسيم وإدراج وحذف، وتعديل الوقت أو مطابقته بوقت الصورة. كل خطوة يمكن التراجع عنها.")
                    HowLine("4", "زر الحفظ أسفل الشاشة يكتب الملف بصيغته؛ «حفظ باسم» يكتبه بصيغة أخرى كما يحوّلها Subtitle Edit.")
                }
            }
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
    var confirmClose by remember { mutableStateOf(false) }
    var rtlSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // 3.0.36: «save as» asks the format first; opening another subtitle asks about unsaved changes first
    var saveAsDialog by remember { mutableStateOf(false) }
    var confirmOther by remember { mutableStateOf(false) }
    // 3.0.28: the multiple replace page, over the list; 3.0.36: the synchronization page;
    // 3.0.41: 4 = Subtitle Edit Point Sync, 5 = Point Sync via Other Subtitle
    var page by rememberSaveable { mutableStateOf(0) }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) ed.linkImages(com.abdulrahman.hardsubocr.data.Saf.folderFromTree(context, uri))
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.linkVideo(uri)
    }
    // 3.0.36: another subtitle file (the video, if any, stays)
    val openOther = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.openFile(uri) { vm.message = it }
    }
    // 3.0.36: «save as» in each format, under its own type (Android names the file by it)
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

    val bar: @Composable () -> Unit = {
        EditorBar(
            vm, review = review.size, filter = filter, onFilter = { filter = it },
            searching = searching,
            onSearch = { searching = !searching; if (!searching) ed.findHit = null },
            onClose = { if (ed.dirty) confirmClose = true else ed.close() },
            onSaveAs = { saveAsDialog = true },
            onOpenOther = { if (ed.dirty) confirmOther = true else openOther.launch(SUBTITLE_TYPES) },
            onSync = { page = 2 },
            onPointSync = { page = 4 },
            onEncoding = { page = 3 },
            onShare = {
                if (ed.dirty || ed.uri == null) save()
                ed.uri?.let { shareSrt(context, it) }
            },
            onLink = { pickImages.launch(null) },
            onCloseImages = { ed.unlinkImages(); vm.message = "أُغلق مجلد الصور" },
            onRtl = { rtlSheet = true },
            onMultipleReplace = { page = 1 },
            onDeleteMarked = { confirmDelete = true },
            onPickVideo = { pickVideo.launch(arrayOf("video/*")) },
            onCloseVideo = { ed.unlinkVideo() }
        )
    }

    // 3.0.29/41: the video's player lives across subpages (Sync, Point Sync, Replace, Encoding) so mpv
    // never tears down or changes surface while switching tools, and Point Sync can read/seek it live.
    val slot = rememberPlayer(ed.video)
    // 3.0.31: kept while another tab is shown: its video waits, paused (stays active across Point Sync preview)
    PauseWhenHidden(slot)
    val look = remember { SubtitleLook(vm.s) }
    val ui = remember { EditorPlayerUi() }
    if (slot != null) PlayerEffects(vm, slot, ui)
    val full = page == 0 && slot != null && ed.fullscreen
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    // the line on the video is brought into view as it plays or as the seek bar moves (not while a finger scrolls the list)
    LaunchedEffect(Unit) {
        var auto = false
        snapshotFlow { ed.playing }
            .collectLatest { now ->
                if (now == null || ed.marking) return@collectLatest
                if (listState.isScrollInProgress && !auto) return@collectLatest
                val pos = shown.indexOf(now)
                if (pos < 0) return@collectLatest
                val visible = listState.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull()?.index ?: 0
                val last = visible.lastOrNull()?.index ?: 0
                // one line before it stays in view, for its context
                if (pos <= first || pos >= last - 1) {
                    auto = true
                    try { listState.animateScrollToItem((pos - 1).coerceAtLeast(0)) } finally { auto = false }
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
        onBack = { page = 0 },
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
                    if (slot != null && chrome.wide && chrome.short) {
                        // 3.0.29: a phone on its side with a video: the lines (opened in place) beside the video, the
                        // border between them dragged to give either more room
                        var side by remember { mutableStateOf(vm.s.editorVideoSide.coerceIn(0.32f, 0.68f)) }
                        BoxWithConstraints(Modifier.fillMaxSize().padding(start = chrome.start)) {
                            val total = with(density) { maxWidth.toPx() }
                            Row(Modifier.fillMaxSize()) {
                                Column(Modifier.weight(1f - side).fillMaxHeight()) {
                                    bar()
                                    LazyColumn(
                                        Modifier.weight(1f).fillMaxWidth().imePadding(),
                                        state = listState,
                                        contentPadding = PaddingValues(top = 2.dp, bottom = chrome.bottom)
                                    ) {
                                        items(shown, key = { ed.cues[it].id }) { i ->
                                            CueCard(vm, i, Modifier.animateItem().padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                        if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                    }
                                }
                                SplitHandle(
                                    vertical = false,
                                    onDrag = { d -> side = (side - d / total).coerceIn(0.32f, 0.68f) },
                                    onDone = { vm.s.editorVideoSide = side },
                                    thickness = 16.dp
                                )
                                VideoPane(
                                    vm, slot, ui,
                                    Modifier.weight(side).fillMaxHeight().padding(top = chrome.top + 4.dp, bottom = 6.dp, end = 12.dp),
                                    fill = true, compact = true
                                )
                            }
                        }
                    } else if (chrome.twoPane) {
                        var share by remember { mutableStateOf(vm.s.editorVideoShare.coerceIn(0.2f, 0.7f)) }
                        Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
                            Column(Modifier.weight(0.46f).fillMaxHeight()) {
                                bar()
                                LazyColumn(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    state = listState,
                                    contentPadding = PaddingValues(bottom = chrome.bottom)
                                ) {
                                    items(shown, key = { ed.cues[it].id }) { i ->
                                        CueRow(vm, i, Modifier.animateItem().padding(horizontal = 12.dp, vertical = 4.dp))
                                    }
                                    if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                }
                            }
                            BoxWithConstraints(Modifier.weight(0.54f).fillMaxHeight().padding(top = chrome.top + 12.dp, bottom = chrome.bottom, end = 16.dp, start = 4.dp)) {
                                val colH = maxHeight
                                Column(Modifier.fillMaxSize()) {
                                    // 3.0.28: the video above the open line; 3.0.29: its height dragged by the bar under it
                                    if (slot != null) {
                                        VideoPane(vm, slot, ui, Modifier.fillMaxWidth(), videoModifier = Modifier.heightIn(max = colH * share))
                                        SplitHandle(
                                            vertical = true,
                                            onDrag = { d -> share = (share + d / with(density) { colH.toPx() }).coerceIn(0.2f, 0.7f) },
                                            onDone = { vm.s.editorVideoShare = share },
                                            thickness = 14.dp
                                        )
                                    }
                                    val sel = ed.selected
                                    AnimatedContent(sel?.let { ed.cues.getOrNull(it)?.id }, modifier = Modifier.weight(1f), transitionSpec = { Motion.fadeThrough() }, label = "cueDetail") { id ->
                                        val i = ed.cues.indexOfFirst { it.id == id }
                                        if (i < 0) EditorOverviewPane(
                                            vm = vm,
                                            review = review,
                                            hasVideo = slot != null,
                                            onPickVideo = { pickVideo.launch(arrayOf("video/*")) },
                                            onPointSync = { page = 4 }
                                        ) else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
                                            CueEditor(vm, i, big = true)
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
                                if (slot != null) {
                                    // 3.0.37: while finding, the controls fold away (the picture keeps its size: no change of
                                    // the video's surface): the lines found keep their room under the find bar
                                    VideoPane(
                                        vm, slot, ui, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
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
                                LazyColumn(
                                    Modifier.weight(1f).fillMaxWidth().imePadding(),
                                    state = listState,
                                    contentPadding = PaddingValues(top = 4.dp, bottom = chrome.bottom)
                                ) {
                                    items(shown, key = { ed.cues[it].id }) { i ->
                                        CueCard(vm, i, Modifier.animateItem().padding(horizontal = 16.dp, vertical = 6.dp))
                                    }
                                    if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                }
                            }
                        }
                    }
                }
                if (slot != null) {
                    VideoLayer(vm, slot, look, ui, full, parked = page != 0)
                    if (full) FullscreenControls(vm, slot, ui)
                }
            }
        }
    ) { p ->
        when (p) {
            1 -> MultipleReplacePage(vm, handleBack = false, onClose = { page = 0 })
            2 -> SyncPage(
                vm,
                onOpenPointSync = { viaOther -> page = if (viaOther) 5 else 4 },
                handleBack = false,
                onClose = { page = 0 }
            )
            3 -> EncodingPage(vm, handleBack = false, onClose = { page = 0 })
            4 -> PointSyncPage(vm, slot, initialViaOther = false, handleBack = false, onClose = { page = 0 })
            5 -> PointSyncPage(vm, slot, initialViaOther = true, handleBack = false, onClose = { page = 0 })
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
            title = swashTitle("حذف ${ed.marked.size} سطر؟"),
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
    if (rtlSheet) RtlSheet(vm, onDismiss = { rtlSheet = false })
    if (saveAsDialog) {
        // 3.0.36: Subtitle Edit's «Save as» with its format list (the three formats the editor writes)
        LiquidDialog(
            onDismissRequest = { saveAsDialog = false },
            title = swashTitle("حفظ باسم"),
            description = "الصيغة الآن ${ed.format.title}. بصيغة أخرى تُحوَّل الوسوم كما يحوّلها Subtitle Edit (يمكن التراجع عن التحويل).",
            actions = listOf(LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { saveAsDialog = false })
        ) {
            SubFormat.entries.forEach { f ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (f == ed.format) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                        .clickable { saveAsDialog = false; saveAsIn(f) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Hint("⁦${f.ext}⁩")
                    }
                    if (f == ed.format) Icon(AppIcons.Done, null, tint = MaterialTheme.colorScheme.primary)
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
 * 3.0.36: Subtitle Edit's three right-to-left tools (its Edit menu) — on the lines picked, or on every
 * line when none is picked (one undo step each). The editor shows each line as it is in the file (in
 * the direction of its first letter), so what a tool did is seen at once, the same in the list, in the
 * line being edited and on the video.
 */
@Composable
private fun RtlSheet(vm: MainViewModel, onDismiss: () -> Unit) {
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
                "وضع من اليمين لليسار",
                if (rtl) "مفعّل: السطر العربي يظهر كما يقرؤه قارئ العربية، في القائمة وعند التحرير وعلى الفيديو («Right-to-left mode» في Subtitle Edit). أطفئه لترى الأسطر كما هي في الملف."
                else "مطفأ (العرض الأصلي): كل سطر يظهر كما هو في الملف، كما تعرضه المشغّلات ومعاينة Subtitle Edit، يبدأ من اليسار. فإن ظهرت النقطة أو علامة الاستفهام أو الشرطة في الطرف الخطأ فالسطر يحتاج إحدى الأداتين الأوليين.",
                rtl
            ) { rtl = it; vm.s.editorRtl = it; ed.rtlMode = it }
            Spacer(Modifier.height(2.dp))
            Text(
                if (picked) "على ${ed.marked.size} سطر محدد" else "على كل الأسطر (${ed.cues.size})",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
            )
            if (!picked) Hint("لتطبيقها على بعض الأسطر حدّدها أولًا من «تحديد أسطر».")
            RtlTool.entries.forEach { t ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                        .clickable {
                            onDismiss()
                            val n = if (picked) ed.marked.size else ed.cues.size
                            if (picked) ed.rtlToolMarked(t) else ed.rtlTool(null, t)
                            vm.message = "«${t.title}» على $n سطر (يمكن التراجع)"
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Hint(t.what)
                    Text("⁦${t.note}⁩", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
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
    onSearch: () -> Unit,
    onClose: () -> Unit,
    onSaveAs: () -> Unit,
    onOpenOther: () -> Unit,
    onSync: () -> Unit,
    onPointSync: () -> Unit,
    onEncoding: () -> Unit,
    onShare: () -> Unit,
    onLink: () -> Unit,
    onCloseImages: () -> Unit,
    onRtl: () -> Unit,
    onMultipleReplace: () -> Unit,
    onDeleteMarked: () -> Unit,
    onPickVideo: () -> Unit,
    onCloseVideo: () -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var markMenu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = LocalChrome.current.top + 4.dp, bottom = 6.dp, start = 8.dp, end = 8.dp)
    ) {
        // 3.0.28: lines picked by hand — Subtitle Edit's selected lines and its «(selected lines)» tools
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
                Box {
                    IconButton(onClick = { markMenu = true }, enabled = ed.marked.isNotEmpty()) { Icon(AppIcons.Direction, "اتجاه النص") }
                    DropdownMenu(markMenu, onDismissRequest = { markMenu = false }) {
                        RtlTool.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Column { Text(t.title + " (الأسطر المحددة)"); Text(t.note, fontSize = 11.sp, color = scheme.onSurfaceVariant) } },
                                onClick = { markMenu = false; ed.rtlToolMarked(t); vm.message = "«${t.title}» على ${ed.marked.size} سطر" }
                            )
                        }
                    }
                }
                IconButton(onClick = onDeleteMarked, enabled = ed.marked.isNotEmpty()) { Icon(Icons.Filled.Delete, "حذف المحدد", tint = scheme.error) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق الملف") }
            Column(Modifier.weight(1f)) {
                Text("\u2068${ed.name}\u2066${ed.format.ext}\u2069\u2069", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(ed.dirty) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Amber, CircleShape)); Spacer(Modifier.width(6.dp))
                        }
                    }
                    Hint(
                        "${ed.cues.size} مقطع • " + when {
                            ed.picsLoading -> "تحميل الصور…"
                            ed.pics.isNotEmpty() -> "${ed.pics.size} صورة"
                            else -> "بلا صور"
                        } + (ed.readEnc?.takeIf { !it.isUtf8 }?.let { " • ⁦${it.javaName}⁩" } ?: ""),
                        maxLines = 1
                    )
                }
            }
            IconButton(onClick = { ed.undo() }, enabled = ed.canUndo) { Icon(AppIcons.Undo, "تراجع") }
            IconButton(onClick = { ed.redo() }, enabled = ed.canRedo) { Icon(AppIcons.Redo, "إعادة") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "المزيد") }
                // 3.0.36/42: in-window live-refracting Liquid Glass tools overlay
                val hasLines = ed.cues.isNotEmpty()
                val hasSubtitle = ed.uri != null || hasLines
                val hasVideo = ed.video != null
                val hasPics = ed.imagesFolder != null || ed.pics.isNotEmpty()
                val points = ed.syncPoints.size
                EditorToolsSheet(
                    title = if (ed.uri == null && !hasLines) "ترجمة جديدة" else "\u2068${ed.name}\u2066${ed.format.ext}\u2069\u2069",
                    info = if (!hasLines) "لا أسطر بعد • ${ed.format.title}" else "${ed.cues.size} سطر • ${ed.format.title} • يُحفظ ${ed.saveEnc.title}",
                    status = listOf(
                        EditorToolStatus(AppIcons.Movie, if (hasVideo) ed.videoName ?: "فيديو" else "بلا فيديو", hasVideo),
                        EditorToolStatus(AppIcons.Image, if (hasPics) (if (ed.pics.isNotEmpty()) "${ed.pics.size} صورة" else "مجلد صور") else "بلا صور", hasPics),
                        EditorToolStatus(AppIcons.Save, if (ed.dirty) "غير محفوظ" else if (ed.uri != null) "محفوظ" else "لم يُحفظ بعد", !ed.dirty && ed.uri != null)
                    ),
                    groups = listOf(
                        EditorToolGroup("الملف", listOf(
                            EditorTool(AppIcons.FileOpen, if (hasSubtitle) "فتح ترجمة أخرى" else "فتح ترجمة", primary = !hasSubtitle) { onOpenOther() },
                            EditorTool(AppIcons.Save, if (ed.uri == null) "حفظ في ملف" else "حفظ باسم", enabled = hasLines, primary = hasLines && ed.uri == null && ed.dirty) { onSaveAs() },
                            EditorTool(AppIcons.Encoding, "الترميز", value = if (ed.saveEnc.isUtf8) "UTF-8" else "${ed.saveEnc.codePage}") { onEncoding() },
                            EditorTool(Icons.Filled.Share, "مشاركة الملف", enabled = hasLines) { onShare() }
                        )),
                        EditorToolGroup("الفيديو والمزامنة", listOfNotNull(
                            EditorTool(AppIcons.VideoLink, if (hasVideo) "تغيير الفيديو" else "فتح فيديو", primary = hasLines && !hasVideo && !hasPics) { onPickVideo() },
                            if (hasVideo) EditorTool(AppIcons.FullscreenExit, "إغلاق الفيديو") { onCloseVideo() } else null,
                            EditorTool(AppIcons.Image, if (hasPics) "تغيير مجلد الصور" else "ربط مجلد الصور") { onLink() },
                            if (hasPics) EditorTool(Icons.Filled.Close, "إغلاق مجلد الصور") { onCloseImages() } else null,
                            EditorTool(AppIcons.Sync, "مزامنة التوقيت", enabled = hasLines) { onSync() },
                            EditorTool(AppIcons.SetStart, "مزامنة بالنقاط", enabled = hasLines, value = if (points > 0) "$points نقطة" else null) { onPointSync() }
                        )),
                        EditorToolGroup("التحرير", listOf(
                            EditorTool(Icons.Filled.Search, "بحث واستبدال", enabled = hasLines) { if (!searching) onSearch() },
                            EditorTool(AppIcons.FindReplace, "استبدال متعدد", enabled = hasLines) { onMultipleReplace() },
                            EditorTool(AppIcons.Direction, "اتجاه النص", enabled = hasLines) { onRtl() },
                            EditorTool(AppIcons.SelectLines, "تحديد أسطر", enabled = hasLines) { ed.startMarking(ed.selected ?: -1) },
                            EditorTool(AppIcons.SelectAll, "تحديد الكل", enabled = hasLines) { ed.markAll() }
                        ))
                    ),
                    onDismiss = { menu = false },
                    visible = menu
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
            else -> "لا توجد مقاطع."
        }
    )
}

// ============================================================================ one cue

/** A cue on a phone: its picture, its times, its text; chosen, it opens in place to edit. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueCard(vm: MainViewModel, i: Int, modifier: Modifier = Modifier) {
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
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp), refract = false)
            .border(1.5.dp, ring, RoundedCornerShape(24.dp))
            .animateContentSize(Motion.soft())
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
        if (selected) CueEditor(vm, i, big = false)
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

/** A cue in the list beside the editor (wide screens): a small picture, its times and text. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueRow(vm: MainViewModel, i: Int, modifier: Modifier = Modifier) {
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
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .combinedClickable(
                onClick = { if (ed.marking) ed.toggleMark(i) else ed.selected = i },
                onLongClick = { if (ed.marking) ed.toggleMark(i) else ed.startMarking(i) }
            )
            .padding(8.dp)
    ) {
        val pic = ed.picFor(cue.e)
        if (pic != null) {
            SubPicture(pic, Modifier.fillMaxWidth(), widthPx = 640)
            Spacer(Modifier.height(6.dp))
        }
        CueMeta(i, cue.e, ed.flags(i), mark = if (ed.marking) marked else null, now = now)
        CueText(cue.e.text, maxLines = 2, rtl = ed.rtlMode)
    }
}

@Composable
private fun CueMeta(i: Int, e: com.abdulrahman.hardsubocr.core.SubEntry, flags: Set<SubEdit.Flag>, mark: Boolean? = null, now: Boolean = false) {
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
            "⁦${Timestamps.srt(e.startMs)} → ${Timestamps.srt(e.endMs)}⁩",
            style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f)
        )
        Text(String.format(Locale.US, "%.1f ث", (e.endMs - e.startMs) / 1000.0), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
    if (flags.isNotEmpty()) {
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            flags.take(2).forEach { f ->
                Row(
                    Modifier.background(Amber.copy(alpha = 0.15f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(12.dp), tint = Amber)
                    Spacer(Modifier.width(4.dp))
                    Text(f.label, color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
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
 * The cue being edited: its picture large, its text, its times (100 ms steps, or the picture's own),
 * and what can be done to it. [big]: the detail pane of a wide screen.
 */
@Composable
private fun CueEditor(vm: MainViewModel, i: Int, big: Boolean) {
    val ed = vm.editor
    val cue = ed.cues.getOrNull(i) ?: return
    val scheme = MaterialTheme.colorScheme
    val pic = ed.picFor(cue.e)
    var hadEmbedding by remember(cue.id) { mutableStateOf(CueTextEdit.hasEmbedding(cue.e.text)) }
    var field by remember(cue.id) {
        val clean = CueTextEdit.toEditable(cue.e.text)
        mutableStateOf(TextFieldValue(clean, TextRange(clean.length)))
    }
    // External changes (undo / redo / RTL tool / Find & Replace) refresh both the embedding state and visible text.
    LaunchedEffect(cue.e.text) {
        val expectedRaw = CueTextEdit.fromEditable(field.text, hadEmbedding)
        if (expectedRaw != cue.e.text) {
            hadEmbedding = CueTextEdit.hasEmbedding(cue.e.text)
            val clean = CueTextEdit.toEditable(cue.e.text)
            field = TextFieldValue(clean, TextRange(clean.length))
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (pic != null) SubPicture(pic, Modifier.fillMaxWidth(), widthPx = if (big) 1600 else 1080)
        else if (big && ed.imagesFolder != null) DetailNoPicture(linked = true)
        CueMeta(i, cue.e, ed.flags(i))
        val mappedHit = CueTextEdit.mapFindHit(ed.findHit, i, cue.e.text)
        OutlinedTextField(
            field,
            { v ->
                field = v
                ed.setText(i, CueTextEdit.fromEditable(v.text, hadEmbedding))
            },
            modifier = Modifier.fillMaxWidth(),
            // 3.0.28: the match of the find and replace, lit in place
            visualTransformation = findHighlight(mappedHit, i, field.text, scheme.primary.copy(alpha = 0.32f)),
            // Natural content direction in the editing field so cursor & Backspace always match visual text order
            // (Arabic edits RTL, English edits LTR) while list & video preview keep raw file / rtlMode display.
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                textDirection = TextDirection.Content,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                fontSize = if (big) 19.sp else 17.sp
            ),
            minLines = 2,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions.Default
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeStepper("البداية", cue.e.startMs, Modifier.weight(1f), onMinus = { ed.nudge(i, -100, 0) }, onPlus = { ed.nudge(i, 100, 0) })
            TimeStepper("النهاية", cue.e.endMs, Modifier.weight(1f), onMinus = { ed.nudge(i, 0, -100) }, onPlus = { ed.nudge(i, 0, 100) })
        }
        if (pic != null && (pic.startMs != cue.e.startMs || pic.endMs != cue.e.endMs)) {
            LiquidButton(onClick = { ed.timesFromPicture(i) }, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Sync, null, Modifier.size(18.dp))
                Text("وقت الصورة: ⁦${Timestamps.srt(pic.startMs)} → ${Timestamps.srt(pic.endMs)}⁩", maxLines = 1, fontSize = 13.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CueAction(AppIcons.Merge, "دمج بالتالي", enabled = i < ed.cues.size - 1) { ed.mergeNext(i) }
            CueAction(AppIcons.Split, "تقسيم", enabled = cue.e.text.isNotBlank()) {
                val edAt = field.selection.start.takeIf { field.selection.collapsed && it in 1 until field.text.length }
                val rawAt = edAt?.let { CueTextEdit.editableToRawOffset(cue.e.text, it) }
                ed.split(i, rawAt)
            }
            CueAction(AppIcons.Insert, "إدراج بعده") { ed.insertAfter(i) }
            Box {
                var dir by remember { mutableStateOf(false) }
                CueAction(AppIcons.Direction, "اتجاه") { dir = true }
                DropdownMenu(dir, onDismissRequest = { dir = false }) {
                    RtlTool.entries.forEach { t ->
                        DropdownMenuItem(
                            text = { Column { Text(t.title); Text(t.note, fontSize = 11.sp, color = scheme.onSurfaceVariant) } },
                            onClick = { dir = false; ed.rtlTool(i, t) }
                        )
                    }
                }
            }
            CueAction(Icons.Filled.Delete, "حذف", tint = scheme.error) { ed.delete(i) }
        }
        if (!big) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { ed.selected = (i - 1).coerceAtLeast(0) }, enabled = i > 0) { Text("→ السابق") }
                TextButton(onClick = { ed.selected = null }) { Text("تم") }
                TextButton(onClick = { ed.selected = (i + 1).coerceAtMost(ed.cues.size - 1) }, enabled = i < ed.cues.size - 1) { Text("التالي ←") }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LiquidButton(onClick = { ed.selected = (i - 1).coerceAtLeast(0) }, enabled = i > 0, material = GlassMaterial.Clear, minHeight = 40.dp) { Text("→ السابق") }
                LiquidButton(onClick = { ed.selected = (i + 1).coerceAtMost(ed.cues.size - 1) }, enabled = i < ed.cues.size - 1, material = GlassMaterial.Clear, minHeight = 40.dp) { Text("التالي ←") }
            }
        }
    }
}

@Composable
private fun CueAction(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    val c = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .widthIn(min = 54.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = c)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = c, maxLines = 1)
    }
}

/** A time with a step down and up (100 ms). */
@Composable
private fun TimeStepper(label: String, ms: Long, modifier: Modifier = Modifier, onMinus: () -> Unit, onPlus: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.7f))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            // in the reading order of a time: minus on the left, plus on the right, whatever the language
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepButton("−", onMinus)
                    Text(Timestamps.srt(ms), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp))
                    StepButton("+", onPlus)
                }
            }
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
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
    onPickVideo: () -> Unit,
    onPointSync: () -> Unit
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
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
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
                        "\u2068${ed.name}\u2066${ed.format.ext}\u2069\u2069",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Hint(
                        "${ed.format.title} • ${ed.saveEnc.title}" + if (ed.dirty) " • غير محفوظ" else "",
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
                        onClick = onPointSync,
                        material = GlassMaterial.Clear,
                        minHeight = 40.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.SetStart, null, Modifier.size(16.dp))
                        Text("مزامنة بالنقاط", fontSize = 12.5.sp, maxLines = 1)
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
