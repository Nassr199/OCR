package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Bad
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import java.util.Locale

/**
 * The processing tab: the running job's dashboard, or the last job's result, with the log under it
 * (kept after the job ends). On a wide screen the dashboard and the log stand side by side, each
 * scrolling on its own.
 *
 * 3.0.56: under the dashboard too the log is a panel of its own ([LogPanel]): the page ends with the screen, and the log's lines
 * move inside their panel. It folds up to its title, and stays as it was left.
 */
@Composable
fun ProcessTab(vm: MainViewModel, job: State<JobState>, onOpenEditor: (Int) -> Unit, onGoExtract: () -> Unit) {
    val context = LocalContext.current
    // 3.0.55: a tick of the job makes the dashboard's own card and the lines of the log, not the page around them; and behind
    // another tab the page does not follow the ticks at all, only whether a job runs
    val inView = rememberUpdatedState(LocalTabShown.current)
    val now: State<JobState> = remember(job) {
        val held = arrayOf(Snapshot.withoutReadObservation { job.value })
        derivedStateOf(referentialEqualityPolicy()) {
            val n = job.value
            if (inView.value || n::class != held[0]::class) held[0] = n
            held[0]
        }
    }
    val kind by remember(now) { derivedStateOf { now.value::class } }
    val chrome = LocalChrome.current
    var logFilter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    val saveDiag = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { vm.saveDiagnostics(it) }
    var saveAsIndex by remember { mutableIntStateOf(-1) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) {
        vm.saveOutputAs(saveAsIndex, it)
    }
    val onSave: (Int, String) -> Unit = { i, name ->
        if (!vm.saveOutput(i)) {
            saveAsIndex = i; saveAs.launch("$name.srt")
        }
    }
    val diag = DiagActions(save = { saveDiag.launch(vm.diagFileName()) }, share = { vm.shareDiagnostics(context) })
    // read by the panel alone: a line more makes nothing around it anew
    val log = remember(now) { derivedStateOf(referentialEqualityPolicy()) { (now.value as? JobState.Running)?.progress?.log ?: vm.lastLog } }
    var logOpen by remember { mutableStateOf(vm.s.logOpen) }
    // on a short screen the card says the same in less room, and leaves some to the log
    val tight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < if (chrome.twoPane) 560 else 820

    // 3.0.54: what is being worked on here, the stage beside it; the card under it says the rest (the phase stood in both)
    val head by remember(now) {
        derivedStateOf {
            when (val state = now.value) {
                is JobState.Running -> state.progress.let { p ->
                    val name = p.title.ifEmpty { "مهمة الاستخراج" }
                    (Words.apart(name) + (if (p.unitCount > 1) "  •  ${p.unitIndex + 1} من ${p.unitCount}" else "")) to
                        (com.abdulrahman.hardsubocr.core.LogText.phase(p.phase).stage.ifEmpty { "جارية" } to Amber)
                }
                is JobState.Done -> ("المدة " + Timestamps.human(state.elapsedSec)) to ((if (state.stopped) "أُوقف" else "اكتمل") to (if (state.stopped) Amber else Good))
                is JobState.Error -> "انتهت المهمة بخطأ" to ("خطأ" to Bad)
                JobState.Idle -> "لا توجد مهمة الآن" to null
            }
        }
    }

    val header: @Composable () -> Unit = { TabHeader("المعالجة", head.first, head.second, modifier = Modifier.reveal(0), titleOver = true) }
    val main: @Composable () -> Unit = {
        AnimatedContent(
            targetState = kind,
            transitionSpec = { Motion.fadeThrough() using SizeTransform(clip = false) },
            label = "jobState"
        ) { k ->
            // what goes away stays as it was
            val last = remember { arrayOf(Snapshot.withoutReadObservation { now.value }) }
            val st = now.value.takeIf { it::class == k } ?: last[0]
            last[0] = st
            when (st) {
                is JobState.Running -> ProgressCard(st.progress, cardPad.reveal(1), tight)
                is JobState.Done -> ResultCard(
                    title = st.summary, good = !st.stopped, elapsed = st.elapsedSec, details = null,
                    outputs = st.outputs, onEdit = onOpenEditor,
                    onShare = { uri -> shareSrt(context, uri) }, onSave = onSave,
                    onClose = { vm.dismissResult() }, diag = null, modifier = cardPad.reveal(1),
                    offerImages = vm.imagesAfter != com.abdulrahman.hardsubocr.data.ImagesAfter.KEEP,
                    deleting = vm.deletingImages, onDeleteImages = { vm.deleteImages(it) },
                    onReadImages = { vm.readSavedImages(it); onGoExtract() }
                )
                is JobState.Error -> ResultCard(
                    title = st.message, good = false, elapsed = null, details = st.details,
                    outputs = st.outputs, onEdit = onOpenEditor,
                    onShare = { uri -> shareSrt(context, uri) }, onSave = onSave,
                    onClose = { vm.dismissResult() }, diag = diag, modifier = cardPad.reveal(1)
                )
                JobState.Idle -> EmptyJob(onGoExtract, cardPad.reveal(1))
            }
        }
    }
    val hasLog by remember(now) { derivedStateOf { now.value is JobState.Running || log.value.isNotEmpty() } }

    // 3.0.54: the log stands beside the dashboard only when there is one to show, and fills the height of the screen
    if (chrome.twoPane && hasLog) {
        Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
            Box(Modifier.weight(0.46f).fillMaxHeight()) {
                val page = rememberScrollState()
                Column(
                    Modifier.fillMaxSize().underTop(chrome.top, SMALL_TOP) { page.gone() }.verticalScroll(page).padding(top = chrome.top + 8.dp, bottom = chrome.bottom)
                ) { header(); main() }
                PageTitle("المعالجة", chrome.top, { page.gone() }, Modifier.reveal(0), at = 14.dp)
            }
            LogPanel(
                { log.value }, logFilter, { logFilter = it },
                Modifier.weight(0.54f).fillMaxHeight().padding(top = chrome.top + 14.dp, bottom = chrome.bottom - 4.dp, end = 16.dp)
            )
        }
    } else {
        Box(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
            val page = rememberScrollState()
            FoldsBar(page)
            BoxWithConstraints(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize()) {
                CardAndPanel(
                    screen = constraints.maxHeight, top = chrome.top + 8.dp, foot = (chrome.bottom - 10.dp).coerceAtLeast(12.dp), least = 244.dp,
                    modifier = Modifier.fillMaxSize().underTop(chrome.top, SMALL_TOP) { page.gone() }.verticalScroll(page),
                    card = { header(); main() }
                ) {
                    if (hasLog) LogPanel(
                        { log.value }, logFilter, { logFilter = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        open = logOpen, onToggle = { logOpen = !logOpen; vm.s.logOpen = logOpen }, page = page
                    )
                }
                PageTitle("المعالجة", chrome.top, { page.gone() }, Modifier.reveal(0), at = 14.dp)
            }
        }
    }
}

/**
 * 3.0.56: a card and a panel under it: the panel has the room the card leaves on the screen ([screen] px high) and no more, so the
 * page ends with the screen whatever the panel holds. Where less than [least] is left it has that, and the page can be moved.
 */
@Composable
private fun CardAndPanel(screen: Int, top: Dp, foot: Dp, least: Dp, modifier: Modifier, card: @Composable () -> Unit, panel: @Composable () -> Unit) {
    Layout(content = { Column { card() }; Box { panel() } }, modifier = modifier) { (a, b), c ->
        val above = a.measure(c.copy(minWidth = c.maxWidth, minHeight = 0, maxHeight = Constraints.Infinity))
        val from = top.roundToPx() + above.height
        val room = maxOf(screen - from - foot.roundToPx(), least.roundToPx())
        val under = b.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth, minHeight = 0, maxHeight = room))
        layout(c.maxWidth, maxOf(from + under.height + foot.roundToPx(), c.minHeight)) {
            above.place(0, top.roundToPx())
            under.place(0, from)
        }
    }
}

/** No job yet: what this tab will show, and the way to start one. */
@Composable
private fun EmptyJob(onGoExtract: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer.copy(alpha = 0.7f), RoundedCornerShape(28.dp))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
            .padding(horizontal = 24.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(76.dp)
                .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.secondaryContainer)), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(AppIcons.Activity, null, Modifier.size(38.dp), tint = scheme.onPrimaryContainer) }
        Spacer(Modifier.height(4.dp))
        Text(swashTitle("لا توجد مهمة الآن"), fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text(
            "اختر المحرك والمصدر من «الاستخراج» ثم اضغط زر البدء. يظهر هنا تقدّم المهمة وسجلها، ثم ملفات الترجمة الناتجة.",
            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        LiquidButton(onClick = onGoExtract, material = GlassMaterial.Tinted) { Text("الذهاب إلى الاستخراج") }
    }
}
