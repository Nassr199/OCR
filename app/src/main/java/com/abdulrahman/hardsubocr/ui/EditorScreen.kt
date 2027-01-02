package com.abdulrahman.hardsubocr.ui

import androidx.compose.runtime.DisposableEffect
import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import kotlinx.coroutines.flow.collectLatest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.OneOf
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
        if (isOpen) {
            // (left last of all that is on the page: what is there still reads the file as it goes)
            androidx.compose.runtime.DisposableEffect(ed) { onDispose { ed.gone(); vm.filmSubs.look(null) } }
            EditorWorkspace(vm)
        } else EditorStart(
            vm, onOpenFile = { vm.syncOnOpen = false; openSrt.launch(SUBTITLE_TYPES) }, onOpenVideo = { openVideo.launch(VIDEO_TYPES) },
            onSync = { vm.syncOnOpen = true; openSrt.launch(SUBTITLE_TYPES) }
        )
    }
}

/** «Save as»: a new file in the format the subtitle is in, under its own type (Android names the file by it); looked for first where its film is. */
internal class NewSubtitle : androidx.activity.result.contract.ActivityResultContract<SubtitleEditor, android.net.Uri?>() {
    override fun createIntent(context: android.content.Context, input: SubtitleEditor): android.content.Intent =
        android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType(input.format.mime).putExtra(android.content.Intent.EXTRA_TITLE, input.fileName)
            .also { i -> input.video?.let { i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, it) } }
    override fun parseResult(resultCode: Int, intent: android.content.Intent?): android.net.Uri? = intent?.takeIf { resultCode == android.app.Activity.RESULT_OK }?.data
}

/** What the subtitle pickers offer: any file (Android does not know .ass and .vtt by type everywhere). */
internal val SUBTITLE_TYPES = arrayOf("application/x-subrip", "text/vtt", "text/x-ssa", "text/plain", "application/octet-stream", "*/*")
/** What the film pickers offer: videos, and the old films Android has another name for (RMVB, OGM), or none (VOB on some phones). */
internal val VIDEO_TYPES = arrayOf("video/*", "application/vnd.rn-realmedia", "application/vnd.rn-realmedia-vbr", "audio/x-pn-realaudio", "application/ogg", "application/octet-stream")

/** What the font picker offers: Android has several names for them, and older ones have none. */
internal val FONT_TYPES = arrayOf("font/ttf", "font/otf", "font/collection", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/font-sfnt", "application/octet-stream")

// ============================================================================ nothing open

@Composable
private fun EditorStart(vm: MainViewModel, onOpenFile: () -> Unit, onOpenVideo: () -> Unit, onSync: () -> Unit) {
    val chrome = LocalChrome.current
    val results = vm.outputs().withIndex().filter { it.value.entries.isNotEmpty() }
    val open: LazyListScope.() -> Unit = {
            item(key = "header") { TabHeader("التحرير", "تحرير النص والتوقيت والمزامنة", modifier = Modifier.reveal(0)) }
            // 3.0.59: for its text and its times, or for how it looks as well
            item(key = "work") { WorkAs(vm.editorAss, { vm.chooseEditorAss(it) }, cardPad.reveal(1)) }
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
                            ) { Label("فتح") }
                        }
                    }
                }
            }
            item(key = "file") {
                SectionCard("فتح ملف ترجمة", "📄", cardPad.reveal(2)) {
                    Hint("يدعم صيغ SubRip (\u2066.srt\u2069) وASSA (\u2066.ass\u2069) وWebVTT (\u2066.vtt\u2069). يمكنك بعد الفتح ربط الملف بفيديو أو بمجلد صور الترجمة. ولفتح ترجمة مضمّنة في فيديو \u2066MKV\u2069 أو \u2066MP4\u2069 اختر الفيديو نفسه.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenFile, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(20.dp)); Label("اختيار ملف ترجمة")
                    }
                }
            }
            item(key = "video") {
                SectionCard("البدء بفيديو", "🎬", cardPad.reveal(3)) {
                    Hint("افتح الفيديو أولًا، ثم اختر من الترجمات المضمّنة فيه، أو افتح ملف ترجمته من قائمة الأدوات ⋮، أو اكتب ترجمة جديدة مباشرة من موضع الفيديو.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenVideo, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.VideoLink, null, Modifier.size(20.dp)); Label("اختيار فيديو")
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
                        Icon(AppIcons.Sync, null, Modifier.size(20.dp)); Label("اختيار ملف لمزامنته")
                    }
                }
            }
            item(key = "how") {
                SectionCard("طريقة المراجعة", "🔍", cardPad.reveal(5)) {
                    HowLine("1", "تظهر مع كل سطر صورته من الفيديو، فتقارن النص بما كان على الشاشة.")
                    HowLine("2", "تجمع قائمة «للمراجعة» الأسطر التي قد تحتاج إلى تصحيح: بلا نص، أو بلا حروف عربية، أو قصيرة جدًا، أو متداخلة، أو أكثر من سطرين.")
                    HowLine("3", "يمكن دمج الأسطر وتقسيمها وموازنتها، وتعديل التوقيت والمدة بدقة، والتراجع عن كل خطوة.")
                    HowLine("4", if (chrome.wide) "زر الحفظ في الشريط الجانبي يحفظ الملف بصيغته الحالية، و«حفظ باسم» يصدّره بصيغة أخرى مع تحويل الوسوم تلقائيًا." else "زر الحفظ أسفل الشاشة يحفظ الملف بصيغته الحالية، و«حفظ باسم» يصدّره بصيغة أخرى مع تحويل الوسوم تلقائيًا.")
                }
            }
    }
    if (chrome.twoPane) {
        // what to open on one side, what to do with it on the other
        Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
            val first = rememberLazyListState()
            val second = rememberLazyListState()
            LazyColumn(Modifier.weight(1f).fillMaxHeight().underStatus(chrome.top) { first.gone() }, first, contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)) { open() }
            LazyColumn(Modifier.weight(1f).fillMaxHeight().underStatus(chrome.top) { second.gone() }, second, contentPadding = PaddingValues(top = chrome.top + 14.dp, bottom = chrome.bottom)) { more() }
        }
    } else Box(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        FoldsBar(list)
        LazyColumn(
            Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().underStatus(chrome.top) { list.gone() },
            state = list,
            contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)
        ) { open(); more() }
    }
}

@Composable
private fun HowLine(n: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Label(n, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

// ============================================================================ a subtitle open

/** HYDRA's place among the editor's pages. */
private const val PAGE_HYDRA = 7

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
    var pointSyncFromSync by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // opening another subtitle asks about unsaved changes first
    var confirmOther by remember { mutableStateOf(false) }
    // 1 = Multiple Replace, 2 = Sync, 3 = Encoding, 4 = Point Sync, 5 = Point Sync via Other Subtitle, 6 = Styles (3.0.59), 7 = HYDRA (3.0.64)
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
    // 3.0.59: a font from a file, for the styles and the tags
    val openFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.addFont(uri)
    }
    // «save as» in each format, under its own type (Android names the file by it)
    val onSavedAs: (android.net.Uri?) -> Unit = { uri -> if (uri != null) ed.saveAs(uri, onSaved = { u, e -> vm.editorSaved(u, e) }, onError = { vm.message = it }) }
    val saveAs = rememberLauncherForActivityResult(NewSubtitle(), onSavedAs)
    val saveAsIn: (SubFormat) -> Unit = { f -> ed.convertTo(f); saveAs.launch(ed) }
    val save = { if (!vm.saveEditor()) saveAsIn(ed.format) }

    val review by remember { derivedStateOf { ed.cues.indices.filter { ed.flags(it).isNotEmpty() } } }
    // 3.0.57: a line stays among those to review while it is open, though it has been put right (it went from under the fingers)
    val shown by remember {
        derivedStateOf {
            if (filter != 1) ed.cues.indices.toList()
            else ed.selected.let { sel -> if (sel == null || sel !in ed.cues.indices || review.binarySearch(sel) >= 0) review else (review + sel).sorted() }
        }
    }
    val ui = remember { EditorPlayerUi() }
    val steps = LineSteps(stepMs, { stepMs = it }, keepDuration) { keepDuration = it }

    // 3.0.57: the tools, once: in the glass the three dots grow into and, on a tablet, under the open line
    // the film's picture as it is now: the styles are seen on it
    var still by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val goStyles: () -> Unit = { still = ui.still(); page = 6 }
    val goHydra: () -> Unit = { if (ed.head != null) { vm.hydra.opens(ed.playheadMs ?: 0L); page = PAGE_HYDRA } }
    val goSync: (Int, Int) -> Unit = { to, tab -> pointSyncFromSync = false; syncTab = tab; page = to }
    val menu: () -> EditorMenu = {
        val hasLines = ed.cues.isNotEmpty()
        val hasSubtitle = ed.uri != null || hasLines
        val hasVideo = ed.video != null
        val hasPics = ed.imagesFolder != null || ed.pics.isNotEmpty()
        val points = ed.syncPoints.size
        EditorMenu(
            quick = listOf(
                EditorTool(AppIcons.FileOpen, "فتح ترجمة", primary = !hasSubtitle) { if (ed.dirty) confirmOther = true else openOther.launch(SUBTITLE_TYPES) },
                EditorTool(AppIcons.Save, "حفظ باسم", enabled = hasLines, primary = hasLines && ed.uri == null && ed.dirty, opens = ToolOpens.PANEL, panel = PanelTool.SAVE),
                EditorTool(Icons.Filled.Share, "مشاركة", enabled = hasLines) {
                    if (ed.dirty || ed.uri == null) save()
                    ed.uri?.let { shareSrt(context, it, ed.format.mime) }
                },
                EditorTool(AppIcons.SelectLines, "تحديد أسطر", enabled = hasLines) { ed.startMarking(ed.selected ?: -1) }
            ),
            groups = listOfNotNull(
                EditorToolGroup("التوقيت", listOf(
                    EditorTool(AppIcons.Sync, "مزامنة تلقائية", enabled = hasLines, opens = ToolOpens.PAGE) { goSync(2, SyncTab.AUTO) },
                    EditorTool(AppIcons.Clock, "إزاحة التوقيت", enabled = hasLines, opens = ToolOpens.PANEL, panel = PanelTool.SHIFT),
                    EditorTool(AppIcons.SetStart, "مزامنة بالنقاط", enabled = hasLines, value = if (points > 0) Words.count(points, "نقطة", "نقطتان", "نقاط", "نقطة", "نقطة") else null, opens = ToolOpens.PAGE) { goSync(4, syncTab) }
                )),
                EditorToolGroup("النص", listOf(
                    EditorTool(Icons.Filled.Search, "بحث واستبدال", enabled = hasLines) { if (!searching) searching = true },
                    EditorTool(AppIcons.FindReplace, "استبدال متعدد", enabled = hasLines, opens = ToolOpens.PAGE) { page = 1 },
                    EditorTool(AppIcons.Direction, "اتجاه النص", enabled = hasLines, opens = ToolOpens.PANEL, panel = PanelTool.DIRECTION),
                    EditorTool(AppIcons.Encoding, "الترميز", value = if (ed.saveEnc.isUtf8) "UTF-8" else "${ed.saveEnc.codePage}", opens = ToolOpens.PANEL, panel = PanelTool.ENCODING)
                )),
                // 3.0.59: a script's: the other formats have none, and nothing is said of it there
                if (ed.head == null) null else EditorToolGroup("التنسيق", listOf(
                    EditorTool(AppIcons.Styles, "الأنماط", value = Words.num(ed.styles.size), opens = ToolOpens.PAGE) { goStyles() },
                    EditorTool(AppIcons.Tags, "الوسوم", enabled = hasLines, opens = ToolOpens.PANEL, panel = PanelTool.TAGS),
                    EditorTool(AppIcons.Hydra, HYDRA, opens = ToolOpens.PAGE) { goHydra() }
                )),
                EditorToolGroup("الفيديو والصور", listOfNotNull(
                    if (hasVideo) EditorTool(AppIcons.Movie, "الفيديو", value = ed.videoName?.let { Words.file(it) }, named = true, undoName = "إغلاق الفيديو", undo = { ed.unlinkVideo() }) { pickVideo.launch(VIDEO_TYPES) }
                    else EditorTool(AppIcons.VideoLink, "فتح فيديو", primary = hasLines && !hasPics) { pickVideo.launch(VIDEO_TYPES) },
                    if (hasVideo && vm.filmSubs.all.isNotEmpty()) EditorTool(AppIcons.FilmSubtitle, "الترجمات المضمّنة", value = Words.num(vm.filmSubs.all.size), opens = ToolOpens.PANEL, panel = PanelTool.FILM_SUBS) else null,
                    if (hasPics) EditorTool(AppIcons.Image, "مجلد الصور", value = if (ed.pics.isNotEmpty()) Words.pictures(ed.pics.size) else null, undoName = "إغلاق مجلد الصور", undo = { ed.unlinkImages(); vm.message = "أُغلق مجلد الصور" }) { pickImages.launch(null) }
                    else EditorTool(AppIcons.Image, "ربط مجلد الصور") { pickImages.launch(null) }
                ))
            )
        )
    }
    val tools: @Composable (Modifier) -> Unit = { mod ->
        EditorToolsButton(vm, toolsMenu, { toolsMenu = it }, menu(), onSaveIn = { saveAsIn(it) }, onMoreTiming = { goSync(2, SyncTab.SPEED) }, onReadIn = { page = 3 }, modifier = mod)
    }
    val toolsCard: @Composable () -> Unit = {
        EditorToolsCard(vm, menu(), onSaveIn = { saveAsIn(it) }, onMoreTiming = { goSync(2, SyncTab.SPEED) }, onReadIn = { page = 3 })
    }
    val bar: @Composable () -> Unit = {
        EditorBar(
            vm, review = review.size, filter = filter, onFilter = { filter = it },
            searching = searching,
            onSearch = { searching = !searching; if (!searching) ed.findHit = null },
            onClose = { if (ed.dirty) confirmClose = true else ed.close() },
            tools = tools,
            onDeleteMarked = { confirmDelete = true }
        )
    }

    // 3.0.29/41: the video's player lives across subpages (Sync, Point Sync, Replace, Encoding) so mpv
    // never tears down or changes surface while switching tools, and Point Sync can read/seek it live.
    val slot = rememberPlayer(ed.video)
    // 3.0.31: kept while another tab is shown: its video waits, paused (stays active across Point Sync preview)
    PauseWhenHidden(slot)
    val look = remember { SubtitleLook(vm.s) }
    val hand = if (slot != null) rememberEditorHand(vm, slot) else null
    if (slot != null && hand != null) EditorHandEffects(vm, slot, hand)
    // 3.0.62: what subtitles there are inside the film, and the fonts that came with them
    LaunchedEffect(ed.video) { vm.filmSubs.look(ed.video) }
    if (ed.format == SubFormat.ASSA && vm.fonts.film.isNotEmpty()) LaunchedEffect(ed) {
        snapshotFlow { ed.fontsUsed() }.collectLatest { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { vm.fonts.needs(it) } }
    }
    // 3.0.59: the lines of an ASS script over the film, drawn as players draw them
    val ass = if (slot != null && ed.format == SubFormat.ASSA) rememberAssScreen(vm.fonts) else null
    val hydra = vm.hydra
    if (ass != null) WholeScript(if (page == PAGE_HYDRA) hydra.ed else ed, ass)
    val film = slot?.player?.let { p -> hand?.let { h -> remember(p, h) { ToolFilm(p, h) } } }
    val play = remember(hydra, film) { LinePlay(hydra, film) }
    // (its format is another, or the page was there when the phone took the app away: a line is found for it)
    LaunchedEffect(page, ed.head == null) { if (page == PAGE_HYDRA) { if (ed.head == null) page = 0 else if (hydra.hands.lines.isEmpty()) hydra.opens(ed.playheadMs ?: 0L) } }
    DisposableEffect(page) { val it = page; onDispose { if (it == PAGE_HYDRA) hydra.leaves() } }
    // (the fonts inside it, whether there is a film to draw it on or not)
    if (ed.format == SubFormat.ASSA) LaunchedEffect(ed.after) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { vm.fonts.script(ed.after) } }
    val full = page == 0 && slot != null && ed.fullscreen
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val gate = remember { LineGate(listState) }
    // 3.0.56: the grip at the list's side, and what it says of the line it is at
    val rail = remember { RailHold() }
    val railSays: (Int) -> Pair<String, String>? = { at ->
        shown.getOrNull(gate.places.pos(at))?.let { i -> ed.cues.getOrNull(i)?.let { "السطر ${i + 1}" to videoClock(it.e.startMs / 1000.0).substringBefore('.') } }
    }
    // the line on the video is brought into view as it plays or as the seek bar moves (not while a finger scrolls the list,
    // nor for a while after: 3.0.56, whoever looks for a line while the film plays was taken back at the next one spoken)
    LaunchedEffect(hand) {
        var auto = false
        snapshotFlow { ed.playing }
            .collectLatest { now ->
                if (now == null || ed.marking || !rail.lets) return@collectLatest
                if (listState.isScrollInProgress && !auto) return@collectLatest
                val pos = shown.binarySearch(now).let { k -> if (k < 0) -1 else gate.places.index(k) }
                if (pos < 0) return@collectLatest
                // a finger is taking the film somewhere: the list comes to where it halts, not to every line on the way
                if (hand?.held == true) kotlinx.coroutines.delay(90)
                val visible = listState.layoutInfo.visibleItemsInfo
                // (one that is only seen under the page's head is not in view)
                val first = visible.firstOrNull { it.offset + it.size / 2 >= 0 }?.index ?: 0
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

    // 3.0.42: SlideStack gives every editor tool page (Multiple Replace, Sync, Encoding, Point Sync)
    // the app's native iOS/Telegram slide-over transition, parallax depth, and interactive swipe/predictive back
    // while keeping the editor & VideoLayer composed underneath with zero mpv surface recreation.
    SlideStack(
        page = page.takeIf { it != 0 },
        onBack = { closeSubpage() },
        // 3.0.64: the film is over the lines, and over HYDRA's page, which it goes to with it: one view, one player's surface for both
        over = if (slot == null || hand == null) null else { way ->
            Box(Modifier.fillMaxSize().onGloballyPositioned { if (it.isAttached) ui.above = it.positionInRoot() }) {
                val on = page == PAGE_HYDRA
                VideoLayer(vm, slot, hand, look, ui, full, parked = page != 0 && !on, ass = ass, hands = if (on) hydra.panel.now else vm.tags.now, way = way, onTap = if (on) ({ play.toggle() }) else null)
                if (full) FullscreenControls(vm, slot, hand, ui)
            }
        },
        taken = { it == PAGE_HYDRA },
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
                                Headed(Modifier.weight(1f - side).fillMaxHeight(), head = { bar() }) { room ->
                                    Box(Modifier.fillMaxSize().imePadding()) {
                                        LinesInPlace(
                                            vm, shown, listState, gate, steps,
                                            padding = remember(room, chrome) { room.over(top = 2.dp, bottom = chrome.bottom) },
                                            around = PaddingValues(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                            modifier = Modifier.fillMaxSize().underHead(room) { listState.gone() }
                                        ) { NoLines(vm, filter) }
                                        // (on its other side is the border that is dragged)
                                        ListRail(listState, rail, right = true, head = room, foot = 8.dp, says = railSays)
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
                            Headed(Modifier.weight(listShare).fillMaxHeight(), head = { bar() }) { room ->
                                Box(Modifier.fillMaxSize()) {
                                    LinesBeside(
                                        vm, shown, listState, short = chrome.short, padding = remember(room, chrome) { room.over(bottom = chrome.bottom) },
                                        modifier = Modifier.fillMaxSize().underHead(room) { listState.gone() }
                                    ) { NoLines(vm, filter) }
                                    ListRail(listState, rail, right = true, head = room, foot = chrome.bottom, says = railSays)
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
                                    // 3.0.55: the pane of the open line stays from line to line; 3.0.57: the lines go through it
                                    val sel = ed.selected?.takeIf { it in ed.cues.indices }
                                    var last by remember { mutableStateOf(0) }
                                    if (sel != null && last != sel) last = sel
                                    AnimatedContent(sel != null, modifier = Modifier.weight(1f), transitionSpec = { Motion.fadeThrough() }, label = "cueDetail") { open ->
                                        val i = if (open) (sel ?: last) else -1
                                        if (i < 0) EditorOverviewPane(
                                            vm = vm,
                                            review = review,
                                            hasVideo = slot != null,
                                            bottomPadding = chrome.bottom,
                                            onPickVideo = { pickVideo.launch(VIDEO_TYPES) },
                                            onAutoSync = { goSync(2, SyncTab.AUTO) },
                                            tools = if (roomy) toolsCard else null
                                        ) else Column(
                                            Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .imePadding()
                                                .padding(bottom = chrome.bottom)
                                        ) {
                                            val place = shown.binarySearch(i)
                                            LineEditor(
                                                vm, i, beside = true,
                                                stepMs = stepMs, onStepMs = { stepMs = it }, keepDuration = keepDuration, onKeepDuration = { keepDuration = it },
                                                before = if (place < 0) null else shown.getOrNull(place - 1), after = if (place < 0) null else shown.getOrNull(place + 1)
                                            )
                                            if (roomy) {
                                                Spacer(Modifier.height(20.dp))
                                                toolsCard()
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
                            val lines: @Composable (HeadRoom?) -> Unit = { room ->
                                LinesInPlace(
                                    vm, shown, listState, gate, steps,
                                    padding = remember(room, chrome) { room?.over(top = 4.dp, bottom = chrome.bottom) ?: PaddingValues(top = 4.dp, bottom = chrome.bottom) },
                                    around = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.fillMaxSize().then(if (room != null) Modifier.underHead(room) { listState.gone() } else Modifier.softTop(16.dp) { listState.gone() / 40f })
                                ) { NoLines(vm, filter) }
                            }
                            // with no film over them the lines go on under the head, to the top of the screen
                            if (slot == null || hand == null) Headed(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize(), head = { bar() }) { room ->
                                Box(Modifier.fillMaxSize().imePadding()) {
                                    lines(room)
                                    // on the left: the finger on it lies over the lines' ends, not over their words
                                    ListRail(listState, rail, right = false, head = room, foot = chrome.bottom, says = railSays)
                                }
                            } else Column(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize()) {
                                bar()
                                // 3.0.28: the video, fixed above the lines; 3.0.29: as tall as the bar under it is dragged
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
                                Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                                    lines(null)
                                    ListRail(listState, rail, right = false, foot = chrome.bottom, says = railSays)
                                }
                            }
                        }
                    }
                }
                // 3.0.59: the tools of the tags and the file's styles, out of the open line; the film beside them stays in use
                // (on HYDRA's page they are out of what is there)
                if (ed.head != null && page != PAGE_HYDRA) {
                    TagsPopup(vm, vm.tags, ui, film, onHydra = goHydra) { openFont.launch(FONT_TYPES) }
                    StylesPopup(vm, ui, film != null, onManage = goStyles)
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
            PAGE_HYDRA -> HydraSection(vm, hydra, slot, film, play, ui, onAddFont = { openFont.launch(FONT_TYPES) }) { closeSubpage() }
            6 -> StylesPage(vm, still, onLines = { toolsMenu = false; closeSubpage() }, onAddFont = { openFont.launch(FONT_TYPES) }, onClose = { closeSubpage() })
            // (its times applied, the lines are to be seen: the tools it was opened from are shut under it)
            4, 5 -> PointSyncPage(vm, slot, initialViaOther = p == 5, handleBack = false, onDone = { toolsMenu = false; closeSubpage() }, onClose = { closeSubpage() })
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
    FilmSubsAsked(vm) { saveAsIn(ed.format) }
    if (confirmOther) {
        LiquidDialog(
            onDismissRequest = { confirmOther = false },
            title = swashTitle("تعديلات غير محفوظة"),
            description = "هل تحفظ التعديلات على «${ed.fileName}» قبل فتح ترجمة أخرى؟",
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

/** 3.0.62: before a subtitle out of the film takes the place of one with changes; and which one, of a film chosen where a subtitle's file was asked for. */
@Composable
private fun FilmSubsAsked(vm: MainViewModel, onSaveFirst: () -> Unit) {
    val f = vm.filmSubs
    val ed = vm.editor
    f.asked?.let { one ->
        LiquidDialog(
            onDismissRequest = { f.asked = null }, title = swashTitle("تعديلات غير محفوظة"), description = "هل تحفظ التعديلات على «${ed.fileName}» قبل فتح ترجمة أخرى؟",
            actions = listOf(
                LiquidDialogAction("حفظ", DialogActionStyle.Solid) { if (vm.saveEditor()) f.take(one) else { f.asked = null; onSaveFirst() } },
                LiquidDialogAction("فتح دون حفظ", DialogActionStyle.Destructive) { f.take(one) },
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { f.asked = null }
            )
        )
    }
    if (f.choosing && f.asked == null) LiquidDialog(
        onDismissRequest = { f.leave() }, title = swashTitle("الترجمات المضمّنة"), description = "اختر ترجمة لتحريرها.", actions = listOf(LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { f.leave() })
    ) { FilmSubRows(vm, Modifier.verticalScroll(rememberScrollState())) }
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
    tools: @Composable (Modifier) -> Unit,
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
                if (ed.marked.size < ed.cues.size) TextButton(onClick = { ed.markAll() }) { Label("الكل") }
                else TextButton(onClick = { ed.markNone() }) { Label("لا شيء") }
                // 3.0.59: of a script: the style of all of them, and the tools of the tags on them
                if (ed.head != null) {
                    GrowsButton(AppIcons.Styles, "النمط", ed.marked.isNotEmpty()) { at, face -> vm.stylePicker.anchor.at = at; vm.stylePicker.anchor.face = face; vm.stylePicker.show() }
                    GrowsButton(AppIcons.Tags, "الوسوم", ed.marked.isNotEmpty()) { at, face -> vm.tags.show(TagPage.ALL, at, face) }
                }
                IconButton(onClick = { markMenu = true }, enabled = ed.marked.isNotEmpty(), modifier = Modifier.size(42.dp)) { Icon(AppIcons.Direction, "اتجاه النص") }
                IconButton(onClick = onDeleteMarked, enabled = ed.marked.isNotEmpty(), modifier = Modifier.size(42.dp)) { Icon(Icons.Filled.Delete, "حذف المحدد", tint = scheme.error) }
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
                            Label(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Hint(t.note)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(4.dp))
            GlassPlate { PlateButton(Icons.Filled.Close, "إغلاق الملف", onClick = onClose) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                // 3.0.54: the name alone, its kind in the line under it (inside an Arabic name the kind stood at its start)
                Text(Words.apart(ed.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(ed.dirty) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Amber, CircleShape)); Spacer(Modifier.width(6.dp))
                        }
                    }
                    // 3.0.59: what it is worked on as, in its three letters, and the way to the others
                    FormatButton(vm)
                    Spacer(Modifier.width(7.dp))
                    val lines = Words.lines(ed.cues.size)
                    val kind = lines
                    val pics = when { ed.picsLoading -> " • تحميل الصور…"; ed.pics.isNotEmpty() -> " • " + Words.pictures(ed.pics.size); else -> "" }
                    val code = ed.readEnc?.takeIf { !it.isUtf8 }?.let { " • \u2066${it.javaName}\u2069" } ?: ""
                    OneOf(listOf(kind + pics + code, kind + pics, kind).distinct(), Modifier, MaterialTheme.typography.bodySmall, scheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassPlate {
                PlateButton(AppIcons.Undo, "تراجع", ed.canUndo) { ed.undo() }
                PlateButton(AppIcons.Redo, "إعادة", ed.canRedo) { ed.redo() }
            }
            Spacer(Modifier.width(8.dp))
            tools(Modifier)
            Spacer(Modifier.width(4.dp))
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
            Spacer(Modifier.width(8.dp))
            GlassPlate(high = 44.dp) { PlateButton(if (searching) Icons.Filled.Close else Icons.Filled.Search, "بحث واستبدال", size = 44.dp, onClick = onSearch) }
        }
        AnimatedVisibility(searching, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            FindReplacePanel(vm)
        }
    }
}

/** No line yet: 3.0.62, where the film has subtitles in it, those are to be chosen from. */
@Composable
private fun NoLines(vm: MainViewModel, filter: Int) {
    if (filter == 1 || vm.editor.cues.isNotEmpty() || vm.filmSubs.all.isEmpty()) return EmptyFilter(filter)
    SectionCard("الترجمات المضمّنة", "", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), subtitle = if (vm.filmSubs.written.isEmpty()) "لا ترجمة نصية بينها" else "اختر ترجمة لتحريرها", icon = AppIcons.FilmSubtitle) {
        FilmSubRows(vm)
        Spacer(Modifier.height(10.dp))
        Hint("أو أضف سطرًا جديدًا من موضع الفيديو.")
    }
}

@Composable
private fun EmptyFilter(filter: Int) {
    CenterNote(
        when {
            filter == 1 -> "لا توجد أسطر تحتاج إلى مراجعة."
            else -> "لا توجد أسطر."
        }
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

/** A line's times written by hand, as its file has them: HH:MM:SS,mmm, or a script's H:MM:SS.cc; and how long it is there. */
@Composable
internal fun DirectTimeDialog(
    ed: SubtitleEditor,
    index: Int,
    startMs: Long,
    endMs: Long,
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val script = ed.format == SubFormat.ASSA
    fun span(ms: Long) = String.format(Locale.ROOT, if (script) "%.2f" else "%.3f", ms / 1000.0)
    var startText by remember(startMs) { mutableStateOf(ed.time(startMs)) }
    var endText by remember(endMs) { mutableStateOf(ed.time(endMs)) }
    var durText by remember(startMs, endMs) { mutableStateOf(span((endMs - startMs).coerceAtLeast(0L))) }

    val parsedStart = SyncTools.parseTimecode(startText)
    val parsedEnd = SyncTools.parseTimecode(endText)
    val valid = parsedStart != null && parsedEnd != null && parsedEnd >= parsedStart

    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("توقيت السطر #${index + 1}"),
        description = if (script) "أدخل التوقيت بصيغة ساعة:دقيقة:ثانية.أجزاء المئة أو عدّل المدة بالثواني." else "أدخل التوقيت بصيغة ساعة:دقيقة:ثانية,مللي أو عدّل المدة بالثواني.",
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
                            durText = span(e - s)
                        }
                    },
                    label = { Text("البداية") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = fieldStyle()
                )
                OutlinedTextField(
                    endText,
                    { v ->
                        endText = v
                        val s = SyncTools.parseTimecode(startText)
                        val e = SyncTools.parseTimecode(v)
                        if (s != null && e != null && e >= s) {
                            durText = span(e - s)
                        }
                    },
                    label = { Text("النهاية") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = fieldStyle()
                )
                OutlinedTextField(
                    durText,
                    { v ->
                        durText = v
                        val s = SyncTools.parseTimecode(startText)
                        val dSec = v.replace(',', '.').trim().toDoubleOrNull()
                        if (s != null && dSec != null && dSec >= 0.1) {
                            endText = ed.time(s + Math.round(dSec * 1000.0))
                        }
                    },
                    label = { Text("المدة (ثانية)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = fieldStyle()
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
    tools: (@Composable () -> Unit)? = null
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
                // what comes next here, and beside it the one other thing there is to begin with
                val first = { ed.selected = if (reviewCount > 0) review.first() else 0 }
                val firstName = if (reviewCount > 0) "بدء المراجعة" else "بدء التحرير"
                val firstIcon = if (reviewCount > 0) Icons.Filled.Warning else AppIcons.EditNote
                LiquidButton(onClick = if (hasVideo) first else onPickVideo, material = GlassMaterial.Tinted, minHeight = 44.dp, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (hasVideo) firstIcon else AppIcons.VideoLink, null, Modifier.size(18.dp))
                    Label(if (hasVideo) firstName else "فتح فيديو للمعاينة")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!hasVideo) LiquidButton(onClick = first, material = GlassMaterial.Clear, minHeight = 40.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.weight(1f)) {
                        Icon(firstIcon, null, Modifier.size(16.dp))
                        Label(firstName, fontSize = 12.5.sp)
                    }
                    LiquidButton(onClick = onAutoSync, material = GlassMaterial.Clear, minHeight = 40.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.weight(1f)) {
                        Icon(AppIcons.Sync, null, Modifier.size(16.dp))
                        Label("مزامنة تلقائية", fontSize = 12.5.sp)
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
                tools?.invoke()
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
        Label(value, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = accent, align = androidx.compose.ui.text.style.TextAlign.Center)
        Label(label, fontSize = 11.sp, color = scheme.onSurfaceVariant, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * A subtitle picture, as wide as its place, no wider than [widthPx] decoded. A strip of the subtitle
 * area keeps its own shape; until it is read, a placeholder of a subtitle strip's shape.
 */
@Composable
internal fun SubPicture(pic: EditorPic, modifier: Modifier = Modifier, widthPx: Int = 1080) {
    val context = LocalContext.current
    // 3.0.57: kept by its picture: a place that stays while its line changes showed the first one's for ever
    var img by remember(pic.uri, widthPx) { mutableStateOf(PictureLoader.cached(pic.uri, widthPx)) }
    LaunchedEffect(pic.uri, widthPx) { if (img == null) img = PictureLoader.load(context, pic.uri, widthPx) }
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
