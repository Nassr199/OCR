@file:OptIn(ExperimentalMaterial3Api::class)

package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.clickable
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.data.Wanted
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.data.SourceMode
import com.abdulrahman.hardsubocr.job.JobOutput
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Bad
import com.abdulrahman.hardsubocr.ui.theme.Good
import java.util.Locale
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import com.abdulrahman.hardsubocr.ui.theme.Label

fun shareSrt(context: Context, uri: Uri, mime: String = "application/x-subrip") {
    val i = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(i, "مشاركة ملف الترجمة"))
}

internal val cardPad = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)

/**
 * The extraction tab: what the next job reads with (engine), what it reads (source) and where it
 * writes (output), under a card that says whether all of it is ready. Cards come in one after another.
 * A wide screen (a tablet, a phone on its side) puts them in two columns beside the navigation rail.
 */
@Composable
fun ExtractTab(
    vm: MainViewModel,
    running: Boolean,
    progress: () -> Float,
    onOpenRoi: () -> Unit,
    onShowProgress: () -> Unit
) {
    val context = LocalContext.current
    val chrome = LocalChrome.current
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.onImagePicked(it) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { vm.onFolderPicked(it) }
    val pickOutput = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { vm.onOutputPicked(it) }
    val pickParent = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { vm.onMultiParentPicked(it) }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.onVideoPicked(it) }
    val saveDiag = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { vm.saveDiagnostics(it) }
    val diag = DiagActions(save = { saveDiag.launch(vm.diagFileName()) }, share = { vm.shareDiagnostics(context) })

    // 3.0.27: one card says what to do next and does it; under it the engine, the source and the output
    // are one group of cards, one open at a time (at first the first that is not ready)
    val readiness = readiness(vm)
    var deckOpen by rememberSaveable { mutableStateOf(readiness.indexOfFirst { !it }) }
    // 3.0.54: on a wide screen the source, the longest card, has the second column to itself and is open from the start
    var sourceOpen by rememberSaveable { mutableStateOf(true) }
    // 3.0.30: the key typed right in the next-step card
    var keyEntry by remember { mutableStateOf(false) }
    LaunchedEffect(readiness[0]) { if (readiness[0]) keyEntry = false }
    // 3.0.60: what there is of this film from before, as its regions and what is looked for in it are set now
    LaunchedEffect(vm.sourceMode, vm.videoInfo, vm.output, vm.regions, vm.darkLines, vm.wanted, vm.subLang, running) { if (!running) vm.lookBefore() }
    val acts = StepActs(
        openCard = { if (it == 1) sourceOpen = true; if (it != 1 || !chrome.twoPane) deckOpen = it },
        enterKey = { keyEntry = true },
        keyEntry = keyEntry,
        closeKey = { keyEntry = false },
        pickImage = { pickImage.launch(arrayOf("image/*")) },
        pickFolder = { pickFolder.launch(null) },
        pickParent = { pickParent.launch(null) },
        pickVideo = { pickVideo.launch(VIDEO_TYPES) },
        pickOutput = { pickOutput.launch(null) }
    )
    val header: LazyListScope.() -> Unit = {
        item(key = "header") {
            TabHeader("HardSub OCR", "استخراج الترجمة العربية المدمجة", logo = true, modifier = Modifier.reveal(0))
        }
        item(key = "crash") {
            AnimatedVisibility(visible = vm.lastErrorReport != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                CrashBanner(vm.lastErrorReport ?: "", diag, onDismiss = { vm.dismissErrorReport() }, modifier = cardPad)
            }
        }
        item(key = "background") {
            // 3.0.13: until set or put away — what keeps a job running with the screen off; 3.0.14: and again
            // after a job the phone froze or put to sleep with the screen off (measured by the service)
            val bg = rememberBackgroundStatus()
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                vm.refreshBackground()
                onPauseOrDispose { }
            }
            LaunchedEffect(running) { if (!running) vm.refreshBackground() }
            AnimatedVisibility(
                visible = !vm.backgroundCardOff && (!bg.ready || vm.backgroundStall != null),
                enter = Motion.expandIn(), exit = Motion.collapseOut()
            ) {
                BackgroundCard(vm, bg, modifier = cardPad.reveal(1))
            }
        }
        item(key = "next") {
            AnimatedContent(
                running,
                transitionSpec = { Motion.fadeThrough().using(SizeTransform(clip = false) { _, _ -> Motion.size }) },
                label = "next"
            ) { busy ->
                if (busy) RunningBanner(progress, onShowProgress, cardPad.reveal(1))
                else NextStepCard(vm, readiness, acts, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 22.dp).reveal(1))
            }
        }
    }
    /** The cards [of]: all three, one open at a time; on a wide screen the engine and the output together, the source on its own. */
    fun LazyListScope.deck(of: List<Int>, title: Boolean = true) {
        if (title) item(key = "deckTitle") { GroupTitle("إعداد الاستخراج") }
        item(key = "deck") {
            val summaries = listOf(
                engineName(vm.engine) + when (vm.engine) {
                    EngineKind.GEMINI -> " • " + vm.geminiModel
                    EngineKind.OPENROUTER -> " • " + vm.openRouterModel.substringAfter('/')
                    EngineKind.LOCAL -> vm.local.effective?.let { " • " + it.name } ?: ""
                    else -> ""
                },
                sourceKind(vm.sourceMode) + " • " + sourceSummary(vm),
                vm.output?.name?.let { iso(it) } ?: if (vm.sourceMode == SourceMode.VIDEO) "اختر مجلدًا" else "بجانب الصور"
            )
            val icons = listOf(AppIcons.Scan, sourceIcon(vm.sourceMode), AppIcons.SaveTo)
            val alone = of.size == 1
            Deck(
                if (alone) (if (sourceOpen) 0 else -1) else of.indexOf(deckOpen), of.size, of.map { summaries[it] }, of.map { readiness[it] },
                icons = of.map { icons[it] },
                onToggle = { n -> val k = of[n]; if (alone) sourceOpen = !sourceOpen else deckOpen = if (deckOpen == k) -1 else k },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp).reveal(2)
            ) { n ->
                when (of[n]) {
                    0 -> EngineCard(vm, enabled = !running)
                    1 -> SourceCard(
                        vm, enabled = !running,
                        onPickImage = acts.pickImage,
                        onPickFolder = acts.pickFolder,
                        onPickParent = acts.pickParent,
                        onPickVideo = acts.pickVideo,
                        onOpenRoi = onOpenRoi
                    )
                    else -> OutputCard(vm, enabled = !running, onPick = acts.pickOutput)
                }
            }
        }
    }

    if (chrome.twoPane) {
        // wide: what to do next on one side, the cards on the other
        val first = androidx.compose.foundation.lazy.rememberLazyListState()
        val second = androidx.compose.foundation.lazy.rememberLazyListState()
        Row(Modifier.fillMaxSize().padding(start = chrome.start).imePadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight().underStatus(chrome.top) { first.gone() },
                state = first,
                contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)
            ) {
                header()
                deck(listOf(0, 2))
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight().underStatus(chrome.top) { second.gone() },
                state = second,
                contentPadding = PaddingValues(top = chrome.top + 14.dp, bottom = chrome.bottom)
            ) {
                deck(listOf(1), title = false)
            }
        }
    } else {
        Box(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            FoldsBar(list)
            LazyColumn(
                Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().underStatus(chrome.top) { list.gone() }.imePadding(),
                state = list,
                contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)
            ) {
                header()
                deck(listOf(0, 1, 2))
            }
        }
    }

    vm.folderDialog?.let { choices ->
        FolderPickerDialog(
            loading = vm.folderDialogLoading,
            choices = choices,
            onToggle = { vm.toggleFolderChoice(it) },
            onAll = { vm.setAllFolderChoices(it) },
            onOther = { pickParent.launch(null) },
            onConfirm = { vm.confirmFolderChoices() },
            onDismiss = { vm.dismissFolderDialog() }
        )
    }
}

/** Title of a tab: the app's mark (on the first tab), the title, one line under it, its status. */
@Composable
fun TabHeader(
    title: String,
    subtitle: String,
    status: Pair<String, Color>? = null,
    logo: Boolean = false,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (logo) {
            // 3.0.31: the app's new mark (AppMark.kt)
            AppMark(
                52.dp,
                Modifier.shadow(12.dp, RoundedCornerShape(15.dp), ambientColor = scheme.primary, spotColor = scheme.primary)
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Label(title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 27.sp), modifier = Modifier.semantics { heading() })
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2)
        }
        if (status != null) {
            Spacer(Modifier.width(8.dp))
            StatusPill(status.first, status.second)
        }
        trailing?.invoke()
    }
}

private fun sourceSummary(vm: MainViewModel): String = when (vm.sourceMode) {
    SourceMode.IMAGE -> vm.image?.name?.let { Words.file(it) } ?: "لم تُختر صورة"
    SourceMode.FOLDER -> vm.folder?.let { f -> iso(f.name) + (vm.folderImages?.let { " • " + Words.pictures(it) } ?: "") } ?: "لم يُختر مجلد"
    SourceMode.MULTI -> if (vm.multi.isEmpty()) "لا توجد مجلدات" else "${Words.count(vm.multi.size, "مجلد واحد", "مجلدان", "مجلدات", "مجلدًا", "مجلد")} • ${Words.pictures(vm.multi.sumOf { it.images.coerceAtLeast(0) })}"
    SourceMode.VIDEO -> vm.video?.name?.let { Words.file(it) } ?: "لم يُختر فيديو"
}

/**
 * A file or folder name inside Arabic text, isolated (FSI…PDI) so its own direction does not pull the
 * text around it: «الحلقة 12_RGBImages • 612 صورة» stays in that order.
 */
internal fun iso(name: String): String = "\u2068$name\u2069"

private fun sourceKind(m: SourceMode): String = when (m) {
    SourceMode.IMAGE -> "صورة"
    SourceMode.FOLDER -> "مجلد صور"
    SourceMode.MULTI -> "مجلدات متعددة"
    SourceMode.VIDEO -> "فيديو"
}

/** Label of the start button for the chosen source. */
fun startLabel(vm: MainViewModel): String =
    if (vm.sourceMode == SourceMode.VIDEO && vm.videoMode == VideoMode.FRAMES_ONLY) "حفظ الصور" else "استخراج"

/** Whether the engine (and its key), the source and the output are set, in that order. */
private fun readiness(vm: MainViewModel): List<Boolean> {
    val imagesOnly = vm.sourceMode == SourceMode.VIDEO && vm.videoMode == VideoMode.FRAMES_ONLY
    // 3.0.30: a key counts once saved (a key half typed in the field flipped the card at each letter).
    // Each engine has its own key: Gemini's saved key says nothing of Vision's; Lens needs none.
    val keyOk = imagesOnly || vm.engine == EngineKind.LENS ||
        // 3.0.46: a local model needs no key: a model chosen, and where it runs set up
        (if (vm.engine == EngineKind.LOCAL) vm.local.ready else vm.keyVersion >= 0 && vm.savedKey(vm.engine).isNotBlank())
    val sourceOk = when (vm.sourceMode) {
        SourceMode.IMAGE -> vm.image != null
        SourceMode.FOLDER -> vm.folder != null
        SourceMode.MULTI -> vm.multi.isNotEmpty()
        SourceMode.VIDEO -> vm.video != null
    }
    val outputOk = vm.output != null || vm.sourceMode != SourceMode.VIDEO
    return listOf(keyOk, sourceOk, outputOk)
}

/** The source kind's mark. */
internal fun sourceIcon(m: SourceMode): androidx.compose.ui.graphics.vector.ImageVector = when (m) {
    SourceMode.IMAGE -> AppIcons.Image
    SourceMode.FOLDER -> AppIcons.Folder
    SourceMode.MULTI -> AppIcons.Folders
    SourceMode.VIDEO -> AppIcons.Movie
}

/** What the next-step card can do: open a card of the group, or ask for a file or a folder. */
private class StepActs(
    val openCard: (Int) -> Unit,
    val enterKey: () -> Unit,
    val keyEntry: Boolean,
    val closeKey: () -> Unit,
    val pickImage: () -> Unit,
    val pickFolder: () -> Unit,
    val pickParent: () -> Unit,
    val pickVideo: () -> Unit,
    val pickOutput: () -> Unit
)

/** One next step: its mark, what it says, and its button (none when all is set). */
private class Step(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val note: String,
    val action: String? = null,
    val act: (() -> Unit)? = null,
    val other: String? = null,
    val onOther: (() -> Unit)? = null
)

private fun stepOf(vm: MainViewModel, todo: Int, acts: StepActs): Step = when (todo) {
    0 -> if (vm.engine == EngineKind.LOCAL) Step(
        AppIcons.EngineLocal,
        if (vm.local.runtime == com.abdulrahman.hardsubocr.core.LocalRuntime.SERVER) "أدخل عنوان الخادم" else "أضِف نموذجًا محليًا",
        if (vm.local.runtime == com.abdulrahman.hardsubocr.core.LocalRuntime.SERVER) "يقرأ النموذج على جهاز آخر في شبكتك أو في Termux. اكتب عنوان خادمه في قسم «محلي»."
        else "النماذج المحلية تقرأ على جوالك بلا إنترنت ولا مفتاح. نزّل نموذجًا جاهزًا أو أضِف ملفات GGUF من جوالك.",
        "فتح «محلي»", { acts.openCard(0) }
    ) else Step(
        AppIcons.Key, "أدخل مفتاح ${engineName(vm.engine)}",
        "لكل محرك مفتاحه، ولا مفتاح محفوظ لـ ${engineName(vm.engine)} بعد. أدخله مرة واحدة ويُحفظ مشفّرًا. Google Lens لا يحتاج إلى مفتاح.",
        "إدخال المفتاح", acts.enterKey, "طريقة الحصول عليه", { acts.openCard(0) }
    )
    1 -> when (vm.sourceMode) {
        SourceMode.IMAGE -> Step(
            AppIcons.Image, "اختر صورة", "صورة ترجمة واحدة تُقرأ، ويُكتب ملف SRT إن حمل اسمها التوقيت.",
            "اختيار صورة", acts.pickImage, "مصدر آخر", { acts.openCard(1) }
        )
        SourceMode.FOLDER -> Step(
            AppIcons.Folder, "اختر مجلد الصور", "صور بأسماء تحمل التوقيت، كالتي يحفظها VideoSubFinder أو هذا التطبيق.",
            "اختيار مجلد", acts.pickFolder, "مصدر آخر", { acts.openCard(1) }
        )
        SourceMode.MULTI -> Step(
            AppIcons.Folders, "أضف مجلدات الحلقات", "اختر المجلد الذي يضم مجلدات الحلقات، ولكل حلقة ملف SRT باسمها.",
            "إضافة مجلدات", acts.pickParent, "مصدر آخر", { acts.openCard(1) }
        )
        SourceMode.VIDEO -> Step(
            AppIcons.Movie, "اختر فيديو", "تُكتشف الترجمة في الفيديو تلقائيًا، ثم تُقرأ ويُكتب ملف SRT للحلقة.",
            "اختيار فيديو", acts.pickVideo, "مصدر آخر", { acts.openCard(1) }
        )
    }
    2 -> Step(
        AppIcons.SaveTo, "اختر مكان الحفظ", "في وضع الفيديو تُحفظ صور الترجمة وملف SRT في مجلد تختاره.",
        "اختيار مجلد", acts.pickOutput
    )
    else -> {
        val imagesOnly = vm.sourceMode == SourceMode.VIDEO && vm.videoMode == VideoMode.FRAMES_ONLY
        Step(
            AppIcons.Done,
            if (imagesOnly) "جاهز لحفظ الصور" else "جاهز للاستخراج",
            listOfNotNull(
                sourceSummary(vm),
                if (imagesOnly) null else engineName(vm.engine)
            ).joinToString(" • ") + "\nابدأ بزر ▶ في الشريط."
        )
    }
}

/**
 * The head of the extraction tab: the one thing to do now, said plainly, with the button that does it
 * (a picker opens straight from here); all set, what will run and how to start it.
 *
 * 3.0.31, drawn anew on the deck's own lines: the same glass card (24 dp, 16 dp in), a 48 dp mark, the
 * title on one line. The mark is a ring of three arcs — engine, source, place to save — each lit once
 * set, the step's icon inside; above the title, which step of the three this is. The buttons side by
 * side, 48 dp high.
 */
@Composable
private fun NextStepCard(vm: MainViewModel, ready: List<Boolean>, acts: StepActs, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val todo = ready.indexOfFirst { !it }
    val accent by animateColorAsState(if (todo < 0) Good else scheme.primary, Motion.quick(), label = "stepAccent")
    Box(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp))
            .drawBehind {
                // a breath of the accent from the card's top, toward the ring
                drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = if (dark) 0.10f else 0.07f), Color.Transparent), 0f, size.height * 0.6f))
            }
    ) {
        AnimatedContent(
            targetState = Triple(todo, vm.sourceMode, todo == 0 && acts.keyEntry),
            transitionSpec = { Motion.fadeThrough().using(SizeTransform(clip = false) { _, _ -> Motion.size }) },
            label = "step"
        ) { (t, _, entry) ->
            val step = stepOf(vm, t, acts)
            val tone = if (t < 0) Good else scheme.primary
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepRing(ready, t, step.icon, tone)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (t < 0) "كل شيء جاهز" else "الخطوة ${t + 1} من ${ready.size}",
                            style = MaterialTheme.typography.labelLarge, color = tone, fontWeight = FontWeight.SemiBold
                        )
                        Label(
                            step.title, style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(step.note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (t < 0) SavedBefore(vm)
                if (t == 0 && entry) {
                    // 3.0.30: the key entered here, the card moves on once it is saved
                    Spacer(Modifier.height(14.dp))
                    KeyEntry(vm, vm.engine, onGuide = { acts.closeKey(); acts.openCard(0) }, onCancel = acts.closeKey)
                } else if (step.action != null && step.act != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        LiquidButton(
                            onClick = step.act,
                            material = GlassMaterial.Tinted,
                            minHeight = 48.dp,
                            shapeRadius = 16.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(step.icon, null, Modifier.size(20.dp))
                            Label(step.action, fontWeight = FontWeight.Bold)
                        }
                        if (step.other != null && step.onOther != null) {
                            LiquidButton(
                                onClick = step.onOther,
                                material = GlassMaterial.Clear,
                                minHeight = 48.dp,
                                shapeRadius = 16.dp,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) { Label(step.other) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3.0.60: the film chosen was extracted before with the very same settings, and its pictures are still there: they can be read
 * by the engine chosen now, at once. A new extraction, by the bar's button, goes through the film again, into a folder of its own.
 */
@Composable
private fun SavedBefore(vm: MainViewModel) {
    val e = vm.before?.saved?.takeIf { vm.sourceMode == SourceMode.VIDEO && vm.videoMode != VideoMode.FRAMES_ONLY }
    // (kept while it folds away)
    var last by remember { mutableStateOf(e) }
    if (e != null) last = e
    AnimatedVisibility(visible = e != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        val x = last ?: return@AnimatedVisibility
        val scheme = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = 0.5f)))
            Spacer(Modifier.height(12.dp))
            Label("استُخرجت صوره من قبل", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                Words.count(x.lines, "صورة سطر واحد", "صورتا سطرين", "صور أسطر", "صورة سطر", "صورة سطر") +
                    (if (x.textCount > 0) "، و" + Words.count(x.textCount, "نص واحد", "نصان", "نصوص", "نصًا", "نص") + " على الشاشة" else "") +
                    "، بالإعدادات المختارة الآن نفسها" + (if (x.readers.isEmpty()) "." else "، وقُرئت بـ ${x.readers.distinct().joinToString(" و") { Words.apart(it) }}.") +
                    " تُقرأ كما هي دون فحص الفيديو من جديد، ويُحفظ الملف بجانبها.",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(12.dp))
            LiquidButton(
                onClick = { vm.readBefore() }, material = GlassMaterial.Clear, minHeight = 48.dp, shapeRadius = 16.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), modifier = Modifier.fillMaxWidth()
            ) {
                Icon(AppIcons.Scan, null, Modifier.size(20.dp))
                Label("قراءتها بـ ${engineName(vm.engine)}", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * The step card's mark: three arcs round the step's icon — engine, source, place to save, from the
 * top and on round the way the reading goes — each lit (in [tone]) once set; the arc of this step
 * a little brighter while it waits.
 */
@Composable
internal fun StepRing(ready: List<Boolean>, todo: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Color) {
    val scheme = MaterialTheme.colorScheme
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val track = scheme.outlineVariant.copy(alpha = 0.45f)
    val lit = ready.mapIndexed { k, ok ->
        animateColorAsState(
            when {
                ok -> tone
                k == todo -> tone.copy(alpha = 0.35f)
                else -> track
            },
            Motion.quick(), label = "ring$k"
        ).value
    }
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val sw = 3.5.dp.toPx()
            val inset = sw / 2
            val arc = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
            val n = lit.size
            val gap = 14f
            val sweep = 360f / n - gap
            lit.forEachIndexed { k, c ->
                // clockwise from the top in left-to-right reading, the other way round in Arabic
                val start = if (rtl) -90f - gap / 2 - (k + 1) * (360f / n) + gap else -90f + gap / 2 + k * (360f / n)
                drawArc(
                    c, start, sweep, false, androidx.compose.ui.geometry.Offset(inset, inset), arc,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
        }
        Box(
            Modifier.size(34.dp).background(tone.copy(alpha = if (isDarkScheme()) 0.18f else 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(19.dp), tint = tone) }
    }
}

/** While a job runs, the extraction tab says so and leads to its progress; its cards are locked. */
@Composable
private fun RunningBanner(fraction: () -> Float, onShow: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    // 3.0.55: behind another tab it stands still, and is where the job is as the tab comes back
    val inView = LocalTabShown.current
    val glide = remember { androidx.compose.animation.core.Animatable(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { fraction() }.coerceIn(0f, 1f)) }
    LaunchedEffect(inView) {
        if (!inView) return@LaunchedEffect
        glide.snapTo(fraction().coerceIn(0f, 1f))
        androidx.compose.runtime.snapshotFlow { fraction().coerceIn(0f, 1f) }.collectLatest { glide.animateTo(it, Motion.soft()) }
    }
    val percent by remember { androidx.compose.runtime.derivedStateOf { String.format(Locale.US, "%.0f%%", glide.value * 100) } }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Amber.copy(alpha = 0.14f))
            .border(1.dp, Amber.copy(alpha = 0.45f), RoundedCornerShape(26.dp))
            .clickable(onClick = onShow)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { glide.value }, modifier = Modifier.fillMaxSize(), color = Amber, strokeWidth = 4.dp,
                trackColor = scheme.surfaceContainerHighest, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            Text(percent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Label("استخراج قيد التشغيل", style = MaterialTheme.typography.titleMedium)
            Hint("الإعدادات مقفلة حتى ينتهي أو توقفه.")
        }
        TextButton(onClick = onShow) { Label("عرض التقدم") }
    }
}

/** «حفظ / مشاركة ملف التشخيص» from the crash banner and the error card. */
class DiagActions(val save: () -> Unit, val share: () -> Unit)

@Composable
internal fun DiagButtons(diag: DiagActions) {
    Hint("ملف التشخيص يحتوي خطوات المعالجة والأخطاء ومعلومات الجهاز، بدون أي مفتاح API.", Modifier.padding(top = 4.dp))
    RowSpaced {
        LiquidButton(onClick = diag.save, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) { IconText(AppIcons.Save, "حفظ ملف التشخيص") }
        LiquidButton(onClick = diag.share, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) { Label("↗ إرساله") }
    }
}

// ============================================================================ crash banner

@Composable
private fun CrashBanner(report: String, diag: DiagActions, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            .border(1.dp, Bad.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null, tint = Bad.ink)
            Spacer(Modifier.width(8.dp))
            Text(swashTitle("أُغلق التطبيق بشكل غير متوقع في المرة السابقة"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "إخفاء") }
        }
        Hint("أرسل ملف التشخيص أو انسخ التقرير للمطوّر ليُصلح السبب بدقة.")
        ErrorDetails(report)
        DiagButtons(diag)
    }
}

// ============================================================================ source

@Composable
private fun SourceCard(
    vm: MainViewModel,
    enabled: Boolean,
    onPickImage: () -> Unit,
    onPickFolder: () -> Unit,
    onPickParent: () -> Unit,
    onPickVideo: () -> Unit,
    onOpenRoi: () -> Unit,
    modifier: Modifier = Modifier
) {
    SectionCard("المصدر", "🗂", modifier) {
        SectionLabel("لغة الترجمة في الفيديو/الصور")
        Segmented(
            listOf(SubLang.ARABIC to "العربية", SubLang.ENGLISH to "English"),
            vm.subLang,
            enabled
        ) { vm.chooseLang(it) }
        Hint(
            if (vm.subLang == SubLang.ARABIC) "كشف وقراءة مضبوطان للخط العربي: الحروف المتصلة والنقاط والتشكيل."
            else "كشف وقراءة مضبوطان للحروف اللاتينية.",
            Modifier.padding(top = 4.dp, bottom = 10.dp, start = 4.dp)
        )
        val modes = listOf(SourceMode.IMAGE, SourceMode.FOLDER, SourceMode.MULTI, SourceMode.VIDEO)
        LiquidTiles(
            listOf(
                TileSpec("🖼", "صورة", "صورة واحدة", icon = AppIcons.Image),
                TileSpec("📁", "مجلد صور", "صور بتوقيت في الاسم", icon = AppIcons.Folder),
                TileSpec("🗂", "مجلدات متعددة", "حلقات كاملة دفعة واحدة", icon = AppIcons.Folders),
                TileSpec("🎬", "فيديو", "اكتشاف تلقائي للترجمة", icon = AppIcons.Movie)
            ),
            selected = modes.indexOf(vm.sourceMode),
            enabled = enabled
        ) { vm.chooseSource(modes[it]) }
        Spacer(Modifier.height(12.dp))
        when (vm.sourceMode) {
            SourceMode.IMAGE -> {
                PathChip(vm.image?.name?.let { Words.file(it) } ?: "لم يتم اختيار صورة", empty = vm.image == null)
                Spacer(Modifier.height(8.dp))
                LiquidButton(onClick = onPickImage, enabled = enabled, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) { Label("اختيار صورة") }
                Hint("إذا كان اسم الصورة يحمل التوقيت (مثل 0_00_10_000__0_00_12_000.png، صيغة VideoSubFinder) يُنشأ ملف SRT، وإلا يُعرض النص فقط.", Modifier.padding(top = 4.dp))
            }
            SourceMode.FOLDER -> {
                val f = vm.folder
                PathChip(
                    if (f == null) "لم يتم اختيار مجلد" else iso(f.name) + (vm.folderImages?.let { "  •  " + Words.pictures(it) } ?: ""),
                    empty = f == null
                )
                Spacer(Modifier.height(8.dp))
                LiquidButton(onClick = onPickFolder, enabled = enabled, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) { IconText(AppIcons.Folder, "اختيار مجلد الصور") }
                Hint("أسماء الصور تحمل التوقيت، مثل ${Words.ltr("0_00_10_000__0_00_12_000.png")}، كما يحفظها VideoSubFinder وهذا التطبيق.", Modifier.padding(top = 4.dp))
            }
            SourceMode.MULTI -> {
                RowSpaced {
                    LiquidButton(onClick = onPickParent, enabled = enabled, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { IconText(AppIcons.Folders, "إضافة مجلدات") }
                    if (vm.multi.isNotEmpty()) {
                        LiquidButton(onClick = { vm.clearMulti() }, enabled = enabled, material = GlassMaterial.Clear) { Label("مسح الكل") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (vm.multi.isEmpty()) {
                    Hint("اختر المجلد الذي يحتوي على مجلدات الحلقات ثم حدّد المطلوب. اسم كل مجلد يصبح اسم ملف SRT.")
                } else {
                    for (row in vm.multi.toList()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp))
                                .padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(iso(row.folder.name), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Hint("${Words.pictures(row.images)} • ${Words.file(row.folder.name + ".srt")}")
                            }
                            IconButton(onClick = { vm.removeMulti(row) }, enabled = enabled) {
                                Icon(Icons.Filled.Delete, "حذف", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            SourceMode.VIDEO -> {
                val v = vm.video
                if (v == null) PathChip("لم يتم اختيار فيديو", empty = true) else FilmTile(Words.file(v.name), vm.videoInfo)
                Spacer(Modifier.height(8.dp))
                RowSpaced {
                    LiquidButton(onClick = onPickVideo, enabled = enabled, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { IconText(AppIcons.Movie, "اختيار فيديو") }
                    LiquidButton(onClick = onOpenRoi, enabled = enabled && v != null, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { IconText(AppIcons.Region, "منطقة الترجمة") }
                }
                val rs = vm.regions.map { it.normalized() }
                val r = rs[0]
                Hint(
                    if (rs.size == 1) String.format(
                        Locale.US, "المنطقة: %d%%–%d%% أفقيًا، %d%%–%d%% عموديًا",
                        (r.left * 100).toInt(), (r.right * 100).toInt(), (r.top * 100).toInt(), (r.bottom * 100).toInt()
                    ) else {
                        // 3.0.51: several regions, each by its place
                        val spans = rs.map { it.span() }
                        (if (rs.size == 2) "منطقتان: " else "${rs.size} مناطق: ") + rs.indices.joinToString("، ") { n ->
                            regionName(spans, n) + String.format(Locale.US, " %d%%–%d%%", (rs[n].top * 100).toInt(), (rs[n].bottom * 100).toInt())
                        }
                    },
                    Modifier.padding(top = 4.dp)
                )
                // 3.0.61: the dialogue and the texts of the picture are two tasks, each with a folder and a file of its own
                if (vm.subLang == SubLang.ARABIC) {
                    Spacer(Modifier.height(10.dp))
                    SectionLabel("المطلوب استخراجه")
                    Segmented(listOf(Wanted.DIALOGUE to "الحوار", Wanted.TEXTS to "نصوص الشاشة", Wanted.BOTH to "كلاهما"), vm.wanted, enabled) { vm.chooseWanted(it) }
                    Hint(
                        when (vm.wanted) {
                            // (the lines of the top are dialogue too: there once a region is set for them)
                            Wanted.DIALOGUE -> (if (rs.map { it.span() }.let { q -> q.indices.any { n -> n > 0 && Regions.atTop(q, n) } }) "أسطر المنطقة الأساسية، ومعها الأسطر العليا من المنطقة التي أضفتها في أعلى الصورة."
                                else "أسطر المنطقة الأساسية، ومعها الأسطر العليا إذا أضفت منطقة في أعلى الصورة.") + " كل سطر من أول إطار ظهر فيه إلى آخر إطار، بلا أسماء الشارة الأجنبية ولا الشعارات."
                            Wanted.TEXTS -> "عنوان الحلقة وترجمة اللوحات و«يتبع» وما شابهها فقط، من الصورة كلها أينما ظهرت. أسطر الحوار، السفلى والعليا، لا تدخل فيها."
                            Wanted.BOTH -> "الحوار بأسطره السفلى والعليا من مناطقه، والعناوين واللوحات من الصورة كلها. كل منهما مستقل بتوقيته ومجلد صوره."
                        },
                        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                    )
                    if (vm.wanted.texts && vm.videoMode != VideoMode.FRAMES_ONLY) SwitchRow(
                        "إظهار نصوص الشاشة في وسط الشاشة",
                        "يُكتب معها الرمز \u2066{\\an5}\u2069 الذي تفهمه أغلب المشغلات. أوقفه إن كان مشغلك يعرضه نصًا.",
                        vm.textsInMiddle, enabled = enabled
                    ) { vm.chooseTextsInMiddle(it) }
                }
                Spacer(Modifier.height(10.dp))
                SectionLabel("بعد تحليل الفيديو")
                Segmented(
                    listOf(VideoMode.FRAMES_AND_TEXT to "استخراج كامل", VideoMode.FRAMES_ONLY to "حفظ الصور فقط"),
                    vm.videoMode,
                    enabled
                ) { vm.chooseVideoMode(it) }
                Hint(
                    if (vm.videoMode == VideoMode.FRAMES_ONLY)
                        "تُحفظ صورة لكل سطر باسم يحمل توقيته، كما يحفظها VideoSubFinder، ثم ينتهي. " +
                            "لقراءة النص لاحقًا اختر «مجلد صور» وحدد مجلد الصور، فتُقرأ كما تُقرأ في الاستخراج الكامل. أبقِ أسماء الصور كما هي، ففيها التوقيت ومكان السطر. لا يحتاج إلى مفتاح."
                    else
                        "على مرحلتين: الأولى تستخرج صور الأسطر كلها، والثانية تقرؤها بـ ${engineName(vm.engine)} وتكتب ملف SRT. " +
                            "وقبل البدء يُختبر ${engineName(vm.engine)} بقراءة واحدة، فلا يبدأ استخراج الصور إن كان المحرك لا يعمل.",
                    Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                )

            }
        }
    }
}

/**
 * 3.0.56: the film chosen: its name, and under it what is known of it, each thing by itself: the size of its picture, its frames
 * a second, how it is written, how long it is and how much room it takes. Their place is kept while they are read.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilmTile(name: String, info: com.abdulrahman.hardsubocr.video.VideoInfo?) {
    val scheme = MaterialTheme.colorScheme
    val seen by androidx.compose.animation.core.animateFloatAsState(if (info != null) 1f else 0f, Motion.quick(), label = "filmFacts")
    Column(
        Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainerHighest, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(9.dp))
        androidx.compose.foundation.layout.FlowRow(
            Modifier.graphicsLayer { alpha = seen },
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val facts = if (info == null) listOf("1920×1080") else listOfNotNull(
                info.shape, info.fps.ifEmpty { null }, info.codec.ifEmpty { null }, info.light,
                if (info.durationUs > 0) Words.clock(info.durationUs / 1000) else null, if (info.size > 0) fileSize(info.size) else null
            )
            for (f in facts) Text(
                Words.ltr(f), color = scheme.onSurfaceVariant, maxLines = 1,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.background(scheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/** «1.42 GB», «716 MB»: thousands, as phones and sites count them. */
private fun fileSize(b: Long): String = if (b >= 1_000_000_000) String.format(Locale.US, "%.2f GB", b / 1e9) else String.format(Locale.US, "%d MB", Math.round(b / 1e6).coerceAtLeast(1))

@Composable
private fun OutputCard(vm: MainViewModel, enabled: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    SectionCard("مكان حفظ الترجمات", "💾", modifier) {
        val o = vm.output
        PathChip(
            o?.let { iso(it.name) } ?: if (vm.sourceMode == SourceMode.VIDEO) "مطلوب لوضع الفيديو" else "تلقائي — داخل مجلد الصور نفسه",
            empty = o == null
        )
        Spacer(Modifier.height(8.dp))
        RowSpaced {
            LiquidButton(onClick = onPick, enabled = enabled, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { IconText(AppIcons.Folder, "اختيار مجلد") }
            if (o != null) LiquidButton(onClick = { vm.clearOutput() }, enabled = enabled, material = GlassMaterial.Clear) { Label("إزالة") }
        }
        // 3.0.60: a folder for each extraction, and which one the next is
        if (vm.sourceMode == SourceMode.VIDEO) Hint(
            "لكل استخراج مجلد مستقل باسم الفيديو، فيه ملف SRT وصور الأسطر وتقرير، ولا يُحذف استخراج سابق." +
                (vm.before?.folder?.takeIf { o != null }?.let { "\nمجلد الاستخراج القادم: ${Words.apart(it)}" } ?: ""),
            Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp)
        )
    }
}

// ============================================================================ results

@Composable
internal fun ResultCard(
    title: String,
    good: Boolean,
    elapsed: Double?,
    details: String?,
    outputs: List<JobOutput>,
    onEdit: (Int) -> Unit,
    onShare: (Uri) -> Unit,
    onSave: (Int, String) -> Unit,
    onClose: () -> Unit,
    diag: DiagActions?,
    modifier: Modifier = Modifier,
    /** 3.0.14: offer to delete each output's subtitle images («اسألني» or images the setting had to keep). */
    offerImages: Boolean = false,
    deleting: List<Int> = emptyList(),
    onDeleteImages: (Int) -> Unit = {},
    onReadImages: (Int) -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    SectionCard(
        title = if (good) "تم الاستخراج" else "النتيجة",
        emoji = "", icon = if (good) AppIcons.Done else Icons.Filled.Warning,
        modifier = modifier,
        trailing = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق") } }
    ) {
        Text(swashTitle(title), fontWeight = FontWeight.Bold, color = if (good) Good.ink else MaterialTheme.colorScheme.error)
        elapsed?.let { Hint("المدة: " + Timestamps.human(it)) }
        if (details != null) {
            Spacer(Modifier.height(4.dp))
            ErrorDetails(details)
        }
        if (diag != null) DiagButtons(diag)
        for ((i, o) in outputs.withIndex()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (o.error == null) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                        tint = (if (o.error == null && !o.partial) Good else Amber).ink, modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (o.plainText != null || o.imagesSaved > 0) Words.apart(o.name) else Words.file(o.name + ".srt"), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(if (o.imagesSaved > 0 && o.entries.isEmpty()) Words.pictures(o.imagesSaved) else Words.lines(o.entries.size), style = MaterialTheme.typography.bodySmall)
                }
                if (o.imagesDeleted && o.info != null) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Good.ink, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Hint(o.info)
                    }
                } else o.info?.let { Hint(it, Modifier.padding(top = 4.dp)) }
                val info = buildList {
                    if (o.uri != null) add("محفوظ في: ${o.savedIn?.let { Words.apart(it) } ?: "الملف المختار"}")
                    else if (o.plainText == null && o.entries.isNotEmpty()) add(if (o.partial) "جزئي — غير محفوظ" else "غير محفوظ")
                    else if (o.imagesSaved == 0 && o.entries.isEmpty() && o.plainText == null && o.error == null) add("لم تُكتشف أي ترجمة")
                    if (o.failures.isNotEmpty()) add("لم تُقرأ: ${Words.pictures(o.failures.size)}")
                    if (o.unread > 0) add("صور لم يُقرأ نصها: ${o.unread}، كُتب مكانها «-» بالتوقيت نفسه")
                    if (o.withoutTimestamp > 0) add("${Words.pictures(o.withoutTimestamp)} بلا توقيت")
                    o.error?.let { add(it) }
                }
                if (info.isNotEmpty()) Hint(info.joinToString("  •  "))
                o.plainText?.let { text ->
                    Spacer(Modifier.height(6.dp))
                    SelectionContainer { PathChip(text) }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { IconText(AppIcons.Copy, "نسخ النص") }
                }
                if (o.failures.isNotEmpty()) {
                    for ((name, err) in o.failures.take(3)) Hint("${Words.apart(name)}: $err")
                }
                if (offerImages && o.images.isNotEmpty() && o.uri != null) {
                    ImagesChip(o.imageCount, maxOf(o.failures.size, o.unread), deleting = i in deleting) { onDeleteImages(i) }
                }
                // 3.0.52: «حفظ الصور فقط»: their text next, without looking for the folder
                if (o.savedImages != null && o.imagesSaved > 0) {
                    Spacer(Modifier.height(8.dp))
                    LiquidButton(onClick = { onReadImages(i) }, material = GlassMaterial.Tinted, minHeight = 42.dp, modifier = Modifier.fillMaxWidth()) { Label("قراءة النص من هذه الصور") }
                }
                if (o.entries.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    RowSpaced {
                        LiquidButton(onClick = { onEdit(i) }, material = GlassMaterial.Tinted, minHeight = 42.dp, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Label("عرض وتعديل")
                        }
                        val uri = o.uri
                        if (uri != null) {
                            LiquidButton(onClick = { onShare(uri) }, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Share, null, Modifier.size(16.dp)); Label("مشاركة")
                            }
                        } else {
                            LiquidButton(onClick = { onSave(i, o.name) }, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) { IconText(AppIcons.Save, "حفظ") }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3.0.14: the subtitle images of a finished full extraction, on its result: a quiet row that asks once —
 * «حذف» turns it into a confirmation in place (with a word when some images were not read), then a
 * short «جارٍ الحذف» while the folders go. «إبقاء» puts it away.
 */
@Composable
private fun ImagesChip(count: Int, failures: Int, deleting: Boolean, onDelete: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    var kept by rememberSaveable { mutableStateOf(false) }
    val danger = MaterialTheme.colorScheme.error
    AnimatedVisibility(
        visible = !kept,
        enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
        exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
    ) {
        Box(
            Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(danger.copy(alpha = if (confirm) 0.14f else 0.07f))
                .border(1.dp, danger.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
        ) {
            AnimatedContent(
                targetState = if (deleting) 2 else if (confirm) 1 else 0,
                transitionSpec = { Motion.fadeThrough() },
                label = "images"
            ) { st ->
                when (st) {
                    0 -> Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = "حذف صور الترجمة") { confirm = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(34.dp).background(danger.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Delete, null, tint = danger, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Label("صور الترجمة", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Hint("${Words.pictures(count)} • " + if (failures > 0) "منها $failures لم تُقرأ" else "لم تعد لازمة بعد حفظ الملف")
                        }
                        Text("حذف", color = danger, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    }
                    1 -> Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("حذف ${Words.pictures(count)} نهائيًا؟", fontWeight = FontWeight.SemiBold)
                        if (failures > 0) Hint("لم تُقرأ ${Words.pictures(failures)}: بعد الحذف لا تمكن إعادة قراءتها.", Modifier.padding(top = 2.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiquidButton(
                                onClick = onDelete,
                                material = GlassMaterial.Tinted,
                                tint = danger,
                                contentColor = Color.White,
                                minHeight = 40.dp
                            ) {
                                Icon(Icons.Filled.Delete, null, Modifier.size(16.dp)); Label("حذف")
                            }
                            TextButton(onClick = { confirm = false; kept = true }) { Label("إبقاء") }
                        }
                    }
                    else -> Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = danger)
                        Spacer(Modifier.width(10.dp))
                        Text("جارٍ حذف الصور…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

// ============================================================================ multi-folder dialog

@Composable
private fun FolderPickerDialog(
    loading: Boolean,
    choices: List<FolderChoice>,
    onToggle: (Int) -> Unit,
    onAll: (Boolean) -> Unit,
    onOther: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("اختيار مجلدات الحلقات"),
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet, onClick = onDismiss),
            LiquidDialogAction("إضافة المحدد", DialogActionStyle.Solid, enabled = !loading, onClick = onConfirm)
        )
    ) {
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp)); Text("جاري البحث عن المجلدات…")
            }
        } else {
            Row {
                TextButton(onClick = { onAll(true) }) { Label("تحديد الكل") }
                TextButton(onClick = { onAll(false) }) { Label("إلغاء التحديد") }
                TextButton(onClick = onOther) { Label("مجلد آخر") }
            }
            LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(choices) { i, c ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggle(i) }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        LiquidCheckbox(checked = c.checked, onCheckedChange = { onToggle(i) })
                        Spacer(Modifier.width(12.dp))
                        Text(iso(c.folder.name), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Words.pictures(c.images), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
