package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.Merge
import com.abdulrahman.hardsubocr.core.MergeMode
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.data.Choice
import com.abdulrahman.hardsubocr.data.ImagesAfter
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

/**
 * 3.0.45: the guided setup — the choices a first extraction depends on, one step at a time, before the first
 * video: how its frames are processed (Rust or Kotlin on the CPU; with Vulkan on the GPU or not), how the pieces
 * of one subtitle are merged, and what becomes of the subtitle images afterwards.
 *
 * Drawn as the extraction tab's step card is (3.0.31): the same glass card, the ring of three arcs lit as each
 * step is done with the step's icon inside, «الخطوة 2 من 3» above its title; the choices as the app's liquid
 * tiles and lists; its buttons the Liquid controls (3.0.40), side by side, 48 dp. Steps move along the reading
 * direction (shared axis); back goes a step back.
 *
 * Nothing is saved until «حفظ الاختيارات» (written as the settings pages write them: each job reads them when it
 * starts); «لاحقًا» saves nothing. It opens by itself once; then from Settings («الإعداد الموجّه»).
 */
@Composable
fun SetupFlow(vm: MainViewModel, onClose: () -> Unit, startStep: Int = 0, rustAvailable: Boolean = RustLetters.usable) {
    val s = vm.s
    val firstRun = remember { !s.setupDone }
    var step by rememberSaveable { mutableIntStateOf(startStep.coerceIn(0, SETUP_STEPS)) }
    var rust by rememberSaveable { mutableStateOf(rustAvailable && s.rust) }
    var gpu by rememberSaveable { mutableStateOf(s.gpu) }
    var merge by rememberSaveable { mutableStateOf(s.mergeChoice) }
    var images by rememberSaveable { mutableStateOf(vm.imagesAfter) }
    var forward by remember { mutableStateOf(true) }
    fun go(to: Int) { forward = to > step; step = to }
    fun save() {
        vm.applySetup(rust, gpu, merge, images)
        go(SETUP_STEPS)
    }
    BackHandler { if (step in 1 until SETUP_STEPS) go(step - 1) else onClose() }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(LocalDensity.current) { Motion.AXIS_DISTANCE.roundToPx() }
    val transition = { Motion.sharedAxisX(forward = forward, rtl = rtl, distancePx = distance) }

    val stepCard: @Composable (Int) -> Unit = { k -> SetupStepCard(k, summary(vm, rust, gpu, merge, images, rustAvailable)) }
    val choices: @Composable ColumnScope.(Int) -> Unit = { k ->
        when (k) {
            0 -> ProcessingChoices(vm, rust, gpu, rustAvailable, { rust = it }, { gpu = it })
            1 -> MergeChoices(vm, merge) { merge = it }
            2 -> ImagesChoices(images) { images = it }
            else -> DoneNote()
        }
    }
    val buttons: @Composable (Modifier) -> Unit = { m ->
        SetupButtons(
            step = step,
            onBack = { go(step - 1) },
            onNext = { if (step < SETUP_STEPS - 1) go(step + 1) else if (step == SETUP_STEPS - 1) save() else onClose() },
            modifier = m
        )
    }
    val header: @Composable () -> Unit = {
        TabHeader(
            if (firstRun) "الإعداد الأول" else "الإعداد الموجّه",
            "ثلاث خطوات قبل أول استخراج من فيديو",
            logo = true,
            trailing = {
                // put off (nothing saved), until the choices are saved
                if (step < SETUP_STEPS) LiquidButton(
                    onClick = onClose,
                    material = GlassMaterial.Clear,
                    minHeight = 40.dp,
                    shapeRadius = 14.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(if (firstRun) "لاحقًا" else "إغلاق", maxLines = 1) }
            }
        )
    }

    Box(Modifier.fillMaxSize()) {
        AppBackground()
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (maxWidth >= 700.dp && maxWidth > maxHeight) {
                // a wide screen (a phone on its side, a tablet): the step on the start side with its buttons,
                // its choices beside it
                Row(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                    Column(Modifier.weight(0.44f).fillMaxHeight().softScroll(rememberScrollState())) {
                        header()
                        AnimatedContent(step, transitionSpec = { transition() }, label = "setupStepWide") { k ->
                            Box(Modifier.padding(horizontal = 16.dp)) { stepCard(k) }
                        }
                        Spacer(Modifier.height(16.dp))
                        buttons(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                    }
                    AnimatedContent(step, Modifier.weight(0.56f).fillMaxHeight(), transitionSpec = { transition() }, label = "setupChoicesWide") { k ->
                        Column(
                            Modifier.fillMaxSize().softScroll(rememberScrollState()).padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) { choices(k) }
                    }
                }
            } else {
                Column(Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize()) {
                    header()
                    AnimatedContent(step, Modifier.weight(1f), transitionSpec = { transition() }, label = "setupStep") { k ->
                        Column(
                            Modifier.fillMaxSize().softScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            stepCard(k)
                            choices(k)
                        }
                    }
                    buttons(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
                }
            }
        }
    }
}

/** 3.0.55: scrolls, and fades away under what stands over it (the title) and over what stands under it (the buttons). */
@Composable
private fun Modifier.softScroll(state: ScrollState): Modifier {
    val over = with(LocalDensity.current) { 20.dp.toPx() }
    return softEnds(20.dp, { state.into(over) }, { state.rest(over) }).verticalScroll(state)
}

/** The setup's steps before its last page («كل شيء جاهز»). */
private const val SETUP_STEPS = 3

private class SetupStepInfo(val title: String, val note: String, val icon: ImageVector)

private fun stepInfo(k: Int, summary: String): SetupStepInfo = when (k) {
    0 -> SetupStepInfo(
        "معالجة الفيديو",
        "كيف تُحلَّل إطارات الفيديو بحثًا عن الترجمة. كل الطرق تعطي النتيجة نفسها، والفرق في السرعة فقط.",
        AppIcons.Tune
    )
    1 -> SetupStepInfo(
        "دمج المقاطع",
        "قد تظهر الترجمة الواحدة في أكثر من صورة: انقسمت حين تغيّر المشهد خلفها، أو تكررت بعد فاصل قصير. الدمج يقرر ما يصير منها ترجمة واحدة في ملف SRT.",
        AppIcons.Merge
    )
    2 -> SetupStepInfo(
        "صور الترجمة",
        "في «استخراج كامل» من فيديو تُحفظ لكل ترجمة صورة في مجلد «اسم الفيديو_RGBImages» ثم تُقرأ. ماذا يحدث لها بعد حفظ ملف SRT؟",
        AppIcons.Image
    )
    else -> SetupStepInfo("كل شيء جاهز", summary, AppIcons.Done)
}

/** What the setup will save (its last page), line by line. */
private fun summary(vm: MainViewModel, rust: Boolean, gpu: Boolean, merge: Choice, images: ImagesAfter, rustAvailable: Boolean): String =
    listOf(
        "المعالجة: " + (if (rust && rustAvailable) "سريع (Rust)" else "أساسي (Kotlin)") + (if (gpu) "، مع المعالج الرسومي" else "، بدون المعالج الرسومي"),
        "الدمج: " + vm.mergeLabel(merge),
        "الصور: " + imagesLabel(images)
    ).joinToString("\n")

private fun imagesLabel(v: ImagesAfter): String = when (v) {
    ImagesAfter.ASK -> "السؤال بعد كل استخراج"
    ImagesAfter.KEEP -> "الاحتفاظ بها"
    ImagesAfter.DELETE -> "حذفها تلقائيًا"
}

/** The step's card: the ring of the three steps, which step this is, its title and what it decides. */
@Composable
private fun SetupStepCard(k: Int, summary: String) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val done = k >= SETUP_STEPS
    val info = stepInfo(k, summary)
    val tone = if (done) Good else scheme.primary
    val accent by animateColorAsState(tone, Motion.quick(), label = "setupAccent")
    Column(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp))
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = if (dark) 0.10f else 0.07f), Color.Transparent), 0f, size.height * 0.6f))
            }
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepRing(List(SETUP_STEPS) { it < k }, if (done) -1 else k, info.icon, tone)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (done) "تم الإعداد" else "الخطوة ${k + 1} من $SETUP_STEPS",
                    style = MaterialTheme.typography.labelLarge, color = tone, fontWeight = FontWeight.SemiBold
                )
                Text(
                    swashTitle(info.title), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(info.note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

/** Back (from the second step on) and on; on the last step «حفظ الاختيارات», then «ابدأ». */
@Composable
private fun SetupButtons(step: Int, onBack: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (step in 1 until SETUP_STEPS) {
            LiquidButton(
                onClick = onBack,
                material = GlassMaterial.Clear,
                minHeight = 48.dp,
                shapeRadius = 16.dp,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) { Text("السابق", maxLines = 1) }
        }
        LiquidButton(
            onClick = onNext,
            material = GlassMaterial.Tinted,
            tint = if (step >= SETUP_STEPS) Good else MaterialTheme.colorScheme.primary,
            minHeight = 48.dp,
            shapeRadius = 16.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (step >= SETUP_STEPS - 1) Icon(AppIcons.Done, null, Modifier.size(20.dp))
            Text(
                when {
                    step < SETUP_STEPS - 1 -> "التالي"
                    step == SETUP_STEPS - 1 -> "حفظ الاختيارات"
                    else -> "ابدأ"
                },
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================================ step 1: processing

@Composable
private fun ProcessingChoices(
    vm: MainViewModel, rust: Boolean, gpu: Boolean, rustAvailable: Boolean,
    onRust: (Boolean) -> Unit, onGpu: (Boolean) -> Unit
) {
    SettingsCard("المعالج المركزي") {
        LiquidTiles(
            listOf(
                TileSpec("🦀", "سريع (Rust)", "أسرع عادةً", badge = if (rustAvailable) "موصى به" else null, icon = AppIcons.Sparkle, mark = Color(0xFFFFA25C) to Color(0xFFD9482B)),
                TileSpec("⚙", "أساسي (Kotlin)", "للمقارنة أو عند مشكلة", icon = AppIcons.Tune, mark = Color(0xFFA594FF) to Color(0xFF5845D2))
            ),
            selected = if (rust && rustAvailable) 0 else 1,
            enabled = rustAvailable,
            modifier = Modifier.padding(top = 4.dp)
        ) { onRust(it == 0) }
        Hint(
            if (!rustAvailable) "الطريقة السريعة غير متاحة على هذا الجهاز، فتعمل الطريقة الأساسية."
            else if (rust) "يقارن التطبيق نتيجته بالطريقة الأساسية أثناء التحليل. إن اختلفت النتيجة أو لم يكن أسرع على جوالك، رجع إلى الطريقة الأساسية تلقائيًا."
            else "الطريقة التي تُقارَن بها الطريقة السريعة. النتيجة نفسها، وعادةً أبطأ.",
            Modifier.padding(top = 8.dp, start = 4.dp)
        )
    }
    SettingsCard("المعالج الرسومي") {
        LiquidTiles(
            listOf(
                TileSpec("🧮", "بدون المعالج الرسومي", "المعالج المركزي فقط", icon = AppIcons.Activity, mark = Color(0xFF6FD3B8) to Color(0xFF1E8C78)),
                TileSpec("🖥", "مع المعالج الرسومي", "عبر Vulkan، إن ناسب جوالك", icon = AppIcons.Scan, mark = Color(0xFF64B5FF) to Color(0xFF2F5BD8))
            ),
            selected = if (gpu) 1 else 0,
            enabled = true,
            modifier = Modifier.padding(top = 4.dp)
        ) { onGpu(it == 1) }
        Hint(
            if (gpu) "في أول 30 إطارًا يحلل التطبيق على المعالجين ويقارن النتيجة والسرعة، ثم يكمل على المعالج الرسومي ما لم يكن المعالج المركزي أسرع منه بوضوح. في بعض الجوالات يكون «بدون المعالج الرسومي» أسرع."
            else "كل التحليل على المعالج المركزي من البداية.",
            Modifier.padding(top = 8.dp, start = 4.dp)
        )
        Hint("سجل الاستخراج يذكر المعالج الذي استُعمل وسرعته.", Modifier.padding(top = 4.dp, start = 4.dp))
        Spacer(Modifier.height(8.dp))
        LiquidButton(onClick = { vm.testGpu() }, enabled = !vm.gpuTesting, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
            Text(if (vm.gpuTesting) "جارٍ الاختبار…" else "اختبار المعالج الرسومي")
        }
        val test = vm.gpuTest
        ResultLine(test, ok = test != null && !test.contains("✖") && !test.contains("⚠"))
    }
}

// ============================================================================ step 2: merging

@Composable
private fun MergeChoices(vm: MainViewModel, merge: Choice, onMerge: (Choice) -> Unit) {
    SettingsCard("طريقة الدمج") {
        ChoiceList(
            listOf(
                ChoiceItem(Choice.AUTO, vm.mergeLabel(Choice.AUTO), "Lens وVision: دمج التكرار. Gemini وOpenRouter والنماذج المحلية: دمج الانقسام فقط."),
                ChoiceItem(Choice.PRO, vm.mergeLabel(Choice.PRO), "يجمع المقاطع المتتالية المتطابقة تقريبًا (90% فأكثر) التي يفصلها أقل من ثلث ثانية في ترجمة واحدة"),
                ChoiceItem(Choice.STRICT_OR_PRECISE, vm.mergeLabel(Choice.STRICT_OR_PRECISE), "يجمع فقط مقطعين متلاصقين بالنص نفسه (ترجمة انقسمت إلى صورتين)، ولا يدمج نصين مختلفين أبدًا"),
                ChoiceItem(Choice.NONE, vm.mergeLabel(Choice.NONE), "كل صورة ترجمة مستقلة بتوقيتها، حتى لو تكرر النص")
            ),
            merge
        ) { onMerge(it) }
    }
    val mode = modeOf(merge, vm.engine, vm.s)
    SettingsCard("مثال: أربع صور من مشهد واحد") {
        MergePreview(mode)
        Hint(
            (if (merge == Choice.AUTO) "مع ${engineName(vm.engine)} (المحرك المختار الآن): ${modeName(mode)}. " else "") +
                "المثال يُحسب بطريقة الدمج نفسها التي يستعملها التطبيق.",
            Modifier.padding(top = 8.dp, start = 4.dp)
        )
    }
}

/** What a choice merges with, for an engine ([Settings.mergeModeFor] for a choice not saved yet). */
private fun modeOf(c: Choice, kind: EngineKind, s: Settings): MergeMode = when (c) {
    Choice.PRO -> MergeMode.PRO
    Choice.STRICT_OR_PRECISE -> MergeMode.STRICT
    Choice.NONE -> MergeMode.NONE
    Choice.AUTO -> s.profileFor(kind)?.merge ?: MergeMode.PRO
}

private fun modeName(m: MergeMode): String = when (m) {
    MergeMode.PRO -> "دمج التكرار"
    MergeMode.STRICT -> "دمج الانقسام فقط"
    MergeMode.NONE -> "بلا دمج"
}

/**
 * Four images of one scene: a line split in two by a scene change (touching, same text), the same line again
 * after a fifth of a second (its question mark not read), then the next line. Merged here by the app's own
 * functions, as Pipeline.mergedResult runs them.
 */
private val MERGE_SAMPLE = listOf(
    SubEntry(0, 1000, "أين كنت؟"),
    SubEntry(1000, 1800, "أين كنت؟"),
    SubEntry(2000, 2600, "أين كنت"),
    SubEntry(2600, 3400, "لا أعرف")
)

private fun merged(mode: MergeMode): List<SubEntry> = when (mode) {
    MergeMode.PRO -> Merge.mergePro(MERGE_SAMPLE, 350, normalize = false)
    MergeMode.STRICT -> Merge.mergeSplits(MERGE_SAMPLE)
    MergeMode.NONE -> Merge.noMerge(MERGE_SAMPLE)
}

private fun subtitlesCount(n: Int): String = when (n) {
    1 -> "ترجمة واحدة"
    2 -> "ترجمتان"
    in 3..10 -> "$n ترجمات"
    else -> "$n ترجمة"
}

/** The images on a time line, and under them what the file gets: time runs the way the reading goes. */
@Composable
private fun MergePreview(mode: MergeMode) {
    val scheme = MaterialTheme.colorScheme
    val out = remember(mode) { merged(mode) }
    val total = MERGE_SAMPLE.maxOf { it.endMs }.toFloat()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("في الصور", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Lane(MERGE_SAMPLE, total, scheme.surfaceContainerHighest, scheme.onSurface)
        Spacer(Modifier.height(10.dp))
        AnimatedContent(out, transitionSpec = { Motion.fadeThrough() }, label = "mergePreview") { list ->
            Column {
                Text(
                    "في ملف SRT: " + subtitlesCount(list.size),
                    style = MaterialTheme.typography.labelMedium, color = scheme.primary, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Lane(list, total, scheme.primaryContainer, scheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun Lane(items: List<SubEntry>, total: Float, fill: Color, ink: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(34.dp)) {
        val w = maxWidth
        items.forEach { e ->
            val start = w * (e.startMs / total)
            val width = (w * ((e.endMs - e.startMs) / total) - 3.dp).coerceAtLeast(8.dp)
            Box(
                Modifier
                    .padding(start = start)
                    .width(width)
                    .fillMaxHeight()
                    .background(fill, RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(e.text, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

// ============================================================================ step 3: images

@Composable
private fun ImagesChoices(images: ImagesAfter, onImages: (ImagesAfter) -> Unit) {
    SettingsCard("بعد «استخراج كامل»") {
        ChoiceList(
            listOf(
                ChoiceItem(ImagesAfter.ASK, imagesLabel(ImagesAfter.ASK), "يظهر في نتيجة الاستخراج زر «حذف» لصوره، فتقرر لكل حلقة."),
                ChoiceItem(ImagesAfter.KEEP, imagesLabel(ImagesAfter.KEEP), "تبقى في مجلد «اسم الفيديو_RGBImages» للمراجعة أو لإعادة القراءة."),
                ChoiceItem(ImagesAfter.DELETE, imagesLabel(ImagesAfter.DELETE), "بعد حفظ ملف SRT، وفقط إذا قُرئت كل الصور؛ وإلا تبقى ويظهر زر «حذف» في النتيجة.")
            ),
            images
        ) { onImages(it) }
    }
}

// ============================================================================ done

@Composable
private fun DoneNote() {
    SettingsCard(null) {
        Text(
            "حُفظت اختياراتك، ويستعملها كل استخراج يبدأ من الآن.",
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium
        )
        Hint(
            "تجدها في الإعدادات: «الفيديو» و«دمج المقاطع». ويُفتح هذا الإعداد من جديد من «الإعداد الموجّه» في الإعدادات.",
            Modifier.padding(top = 6.dp)
        )
    }
}
