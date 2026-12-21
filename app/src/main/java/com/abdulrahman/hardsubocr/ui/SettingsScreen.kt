@file:OptIn(ExperimentalMaterial3Api::class)

package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.data.Choice
import com.abdulrahman.hardsubocr.data.EnhanceChoice
import com.abdulrahman.hardsubocr.data.ImagesAfter
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.core.LetterTrack
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.core.ScanParams
import kotlin.math.roundToInt
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width

/** Settings pages, in the order of the list. */
enum class SettingsPage(val title: String, val emoji: String) {
    APPEARANCE("المظهر", "🎨"),
    READING("القراءة والأداء", "⚡"),
    VIDEO("الفيديو", "🎬"),
    BACKGROUND("العمل في الخلفية", "🔋"),
    MERGE("دمج المقاطع", "🔗"),
    SRT("ملف الترجمة", "📄"),
    LENS("Google Lens", "🔎"),
    CACHE("الاستئناف والذاكرة", "♻"),
    DIAG("سجل التشخيص", "🩺"),
    ABOUT("حول التطبيق", "ℹ️")
}

/** The values shown on the settings pages; every change is saved at once, as before. */
@Stable
class SettingsUi(s: Settings) {
    var workersLens by mutableIntStateOf(s.workersLens)
    var workersAi by mutableIntStateOf(s.workersAi)
    var retries by mutableIntStateOf(s.retries)
    var merge by mutableStateOf(s.mergeChoice)
    var strip by mutableStateOf(s.stripDiacritics)
    var classicOneLine by mutableStateOf(s.classicOneLine)
    var bom by mutableStateOf(s.bom)
    var crlf by mutableStateOf(s.crlf)
    var overwrite by mutableStateOf(s.overwrite)
    var toUtf8 by mutableStateOf(s.autoConvertToUtf8)
    var resume by mutableStateOf(s.resume)
    var region by mutableStateOf(s.lensRegion)
    var gpu by mutableStateOf(s.gpu)
    var rust by mutableStateOf(s.rust)
}

/**
 * Settings: a list of categories, each with what it is set to now; a category opens its own page.
 * Pages move along the reading direction (shared axis): forward = in from the left in Arabic.
 */
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, asTab: Boolean = false) {
    // 3.0.45: read anew when the guided setup saves its choices (it writes the same settings)
    val u = remember(vm.setupVersion) { SettingsUi(vm.s) }
    val chrome = LocalChrome.current
    if (asTab && chrome.twoPane) {
        SettingsTwoPane(vm, u)
        return
    }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // 3.0.31: a page slides over the list (Telegram's way), and back follows the hand (SlideStack.kt)
    SlideStack(
        page = page,
        onBack = { page = null },
        base = { SettingsHub(vm, u, onBack = if (asTab) null else onBack, onOpen = { page = it }) }
    ) { p ->
        SettingsPageScreen(p.title, onBack = { page = null }) { PageContent(p, vm, u) }
    }
}

/**
 * Settings on a wide screen: the list of categories and the open page side by side (the first
 * category open at first); choosing another category changes the page with a fade-through.
 */
@Composable
private fun SettingsTwoPane(vm: MainViewModel, u: SettingsUi) {
    val chrome = LocalChrome.current
    var page by rememberSaveable { mutableStateOf(SettingsPage.READING) }
    // the panes sit beside the rail already: their pages take no room for it again
    CompositionLocalProvider(LocalChrome provides chrome.copy(start = 0.dp)) {
    Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
        Box(Modifier.weight(0.42f).fillMaxHeight()) {
            SettingsHub(vm, u, onBack = null, onOpen = { page = it }, selected = page)
        }
        Box(Modifier.weight(0.58f).fillMaxHeight()) {
            AnimatedContent(targetState = page, transitionSpec = { Motion.fadeThrough() }, label = "settingsDetail") { p ->
                SettingsPageScreen(p.title, onBack = null) { PageContent(p, vm, u) }
            }
        }
    }
    }
}

// ============================================================================ list of categories

@Composable
private fun SettingsHub(vm: MainViewModel, u: SettingsUi, onBack: (() -> Unit)?, onOpen: (SettingsPage) -> Unit, selected: SettingsPage? = null) {
    val cacheLabel = remember(vm.settingsVersion) { vm.cacheSizeLabel() }
    val diagLabel = remember(vm.settingsVersion, vm.diagnostics) { vm.diagSizeLabel() }

    SettingsPageScreen("الإعدادات", onBack) {
        SettingsGroup("الواجهة", Modifier.reveal(1)) {
            Entry(SettingsPage.APPEARANCE, onOpen, selected, (if (Appearance.black && Appearance.mode != com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT) (if (Appearance.mode == com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM) "النظام • ليلي" else "ليلي") else Appearance.mode.title) + " • ${Appearance.design.title}", last = true)
        }
        SettingsGroup("المعالجة", Modifier.reveal(1)) {
            // 3.0.45: the guided setup again (SetupFlow.kt): video processing, merging, images, one step at a time
            SettingsRow("🧭", "الإعداد الموجّه", "معالجة الفيديو والدمج وصور الترجمة، خطوة بخطوة") { vm.openSetup() }
            Entry(SettingsPage.READING, onOpen, selected,
                "Lens وVision: ${u.workersLens} • الذكاء الاصطناعي: ${u.workersAi} • المحاولات: ${u.retries}")
            Entry(SettingsPage.VIDEO, onOpen, selected, listOf(
                "كل إطار", "من أول ظهور للحروف", if (u.rust) "Rust" else "Kotlin", if (u.gpu) "Vulkan" else null
            ).filterNotNull().joinToString(" • "))
            val bg = rememberBackgroundStatus()
            Entry(SettingsPage.BACKGROUND, onOpen, selected,
                if (bg.ready) "مضبوط: الإشعار، وبلا قيود على البطارية والبيانات" else "يحتاج ضبطًا ليكمل والشاشة مطفأة", last = true)
        }
        SettingsGroup("النص والملف", Modifier.reveal(2)) {
            Entry(SettingsPage.MERGE, onOpen, selected, vm.mergeLabel(u.merge))
            Entry(SettingsPage.SRT, onOpen, selected, listOf(
                if (u.bom) "UTF-8 مع BOM" else "UTF-8",
                if (u.crlf) "CRLF" else "LF",
                if (u.overwrite) "استبدال الملف" else "اسم جديد"
            ).joinToString(" • "), last = true)
        }
        SettingsGroup("الخدمات والبيانات", Modifier.reveal(3)) {
            Entry(SettingsPage.LENS, onOpen, selected, "رمز الدولة ${u.region.ifBlank { "US" }}")
            Entry(SettingsPage.CACHE, onOpen, selected, (if (u.resume) "الاستئناف مفعّل" else "الاستئناف متوقف") + " • $cacheLabel")
            Entry(SettingsPage.DIAG, onOpen, selected, (if (vm.diagnostics) "مفعّل" else "متوقف") + " • $diagLabel", last = true)
        }
        SettingsGroup("التطبيق", Modifier.reveal(4)) {
            Entry(SettingsPage.ABOUT, onOpen, selected, "الإصدار ${BuildConfig.VERSION_NAME}", last = true)
        }
    }
}

@Composable
private fun Entry(p: SettingsPage, onOpen: (SettingsPage) -> Unit, selected: SettingsPage?, summary: String, last: Boolean = false) {
    SettingsRow(p.emoji, p.title, summary, divider = !last, selected = p == selected) { onOpen(p) }
}


/**
 * One settings page: large title that folds into the bar while scrolling, content in 16 dp margins.
 * A phone on its side has little height: a one-line bar that stays (its own pinned scroll behaviour;
 * a collapsing behaviour with no large bar attached to it would swallow every upward scroll).
 */
@Composable
internal fun SettingsPageScreen(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val chrome = LocalChrome.current
    val bar = if (chrome.short) TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    else TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.padding(start = chrome.start).nestedScroll(bar.nestedScrollConnection),
        // the tab's own surface (the app background) shows through, under the frosted bar
        containerColor = Color.Transparent,
        // 3.0.45: no room kept under the page for the navigation bar: the page scrolls on under it, edge to edge as
        // every other tab does (its end padding, chrome.bottom, keeps the last card clear of the bars). The default
        // insets ended the page above the gesture bar, a band cut straight across the bottom of the screen.
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            val titleText: @Composable () -> Unit = { Text(swashTitle(title), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val back: @Composable () -> Unit = {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            }
            // a phone on its side has little height: a one-line bar instead of the large title
            if (chrome.short) {
                TopAppBar(
                    title = titleText, navigationIcon = back,
                    // the page scrolls below the bar (its content is clipped there): the bar stays clear when it
                    // scrolls, instead of turning into a dark box over the app's background
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent
                    ),
                    scrollBehavior = bar
                )
            } else {
                LargeTopAppBar(
                    title = titleText, navigationIcon = back,
                    colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                    scrollBehavior = bar
                )
            }
        }
    ) { padding ->
        val scroll = rememberScrollState()
        FoldsBar(scroll)
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = maxOf(32.dp, chrome.bottom))
                .reveal(0),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) { content() }
    }
}

// ============================================================================ pages

/** A point about the engine: its name, and what it does in a sentence. */
@Composable
private fun EnginePoint(title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Box(Modifier.padding(top = 8.dp).size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(swashTitle(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Hint(text)
        }
    }
}

@Composable
private fun PageContent(p: SettingsPage, vm: MainViewModel, u: SettingsUi) {
    val s = vm.s
    when (p) {
        SettingsPage.APPEARANCE -> AppearancePage(s)
        SettingsPage.READING -> {
            SettingsCard("الطلبات المتزامنة") {
                SliderRow("Google Lens / Vision", "${u.workersLens}", u.workersLens.toFloat(), 1f..8f, 6,
                    onChange = { u.workersLens = it.roundToInt() }, onDone = { s.workersLens = u.workersLens })
                Hint("الحد الأعلى للصور المرسلة في الوقت نفسه إلى Google Lens وGoogle Vision.")
                Spacer(Modifier.height(8.dp))
                SliderRow("Gemini / OpenRouter", "${u.workersAi}", u.workersAi.toFloat(), 1f..12f, 10,
                    onChange = { u.workersAi = it.roundToInt() }, onDone = { s.workersAi = u.workersAi })
                Hint("الحد الأعلى للصور المرسلة في الوقت نفسه إلى Gemini وOpenRouter. إذا ردّت أي خدمة بأنها مزدحمة يُخفَّض العدد تلقائيًا ثم يعود تدريجيًا.")
            }
            SettingsCard("إعادة المحاولة") {
                SliderRow("المحاولات لكل صورة", "${u.retries}", u.retries.toFloat(), 0f..10f, 9,
                    onChange = { u.retries = it.roundToInt() }, onDone = { s.retries = u.retries })
                Hint("تُعاد الصورة إذا انقطعت الشبكة أو تعطلت الخدمة مؤقتًا، وتُقرأ الصور التي فشلت مرة أخرى في نهاية المهمة. المفتاح غير الصالح أو نفاد الرصيد يوقف المهمة فورًا.")
            }
        }

        SettingsPage.VIDEO -> {
            // 3.0.20: one engine and nothing to set in it. Each knob that was here decided something the engine
            // now decides by its letters logic, and each could only cost lines (measured on real frames): skipping
            // frames misses short lines (every 2: none under 7 frames); a minimum above the shortest line caught
            // (4 frames) drops short lines, one below it drops only fragments the letters join anyway; «سريع» and
            // «حساس لكل تغيير» alone gave the results the reports showed (both still run inside it, as evidence).
            val engine = remember(vm.settingsVersion) { ScanParams.preset(s.subLang) }
            SettingsCard("المحرك") {
                // 3.0.51: what the engine does, a point at a time (it was one long paragraph)
                Text("يتابع حروف الترجمة في كل إطار من الفيديو، داخل المنطقة التي تحددها فقط.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                EnginePoint("البداية", "أول إطار تظهر فيه حروف السطر. وإن دخل السطر بالتلاشي فمن الإطار الذي بدأت فيه حروفه بالظهور.")
                EnginePoint("النهاية", "أول إطار تغيب عنه حروف السطر.")
                EnginePoint("التوقيت في الملف", "في منتصف المدة بين الإطار والذي قبله، كما يكتبه Aegisub، فيظهر السطر مع إطاره نفسه في كل مشغل.")
                EnginePoint("ما يُعد ترجمة", "يتعلم المحرك من الفيديو نفسه كيف رُسمت ترجمته: لونها وسماكة حروفها وارتفاعها ومحاذاتها. أسماء الشارة والشعارات وكتابة المشهد لا تقطع السطر.")
                EnginePoint("الصور", "صورة واحدة لكل سطر، تضم المنطقة كاملة كما حددتها.")
                EnginePoint("أكثر من منطقة", "إن كانت شخصية ثانوية تتكلم في أعلى الفيديو فأضف لسطورها منطقة من شاشة «منطقة الترجمة». لكل منطقة توقيتها المستقل.")
                Spacer(Modifier.height(10.dp))
                RowSpaced {
                    // the shortest line it catches: the time the same letters must stay to begin one
                    StatTile("أقصر سطر", "${LetterTrack.CONFIRM_US / 1000} مللي ثانية", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    StatTile("أطول انقطاع داخل السطر", "${engine.bridgeMs} مللي ثانية", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Hint("لا يحتاج المحرك إلى ضبط. الحروف الداكنة على خلفية فاتحة، وخيارها في شاشة المنطقة، تُكشف بطريقة أخرى وللمنطقة الأولى وحدها.")
            }
            SettingsCard("صور الترجمة بعد «استخراج كامل»") {
                ChoiceList(
                    listOf(
                        ChoiceItem(ImagesAfter.ASK, "اسألني بعد كل استخراج", "يظهر في نتيجة الاستخراج زر «حذف» لصوره، فتقرر لكل حلقة."),
                        ChoiceItem(ImagesAfter.KEEP, "احتفظ بها", "تبقى في مجلد «اسم الفيديو_RGBImages» للمراجعة أو لإعادة القراءة."),
                        ChoiceItem(ImagesAfter.DELETE, "احذفها تلقائيًا", "بعد حفظ ملف SRT، وفقط إذا قُرئت كل الصور؛ وإلا تبقى ويظهر زر «حذف» في النتيجة.")
                    ),
                    vm.imagesAfter
                ) { vm.chooseImagesAfter(it) }
            }
            SettingsCard("المعالج المركزي") {
                SwitchRow(
                    "المحرك السريع (Rust)",
                    "تحليل كل إطار بكود Rust أصلي على أنوية جوالك (تعليمات NEON على arm64)، ومتابعة الأسطر على خيط مستقل بينما يُفك ترميز الإطار التالي. يُقارن Rust بكود Kotlin بكسلًا بكسل أثناء التحليل، وأي اختلاف يوقفه، ولا يبقى إلا إن كان أسرع. أطفئه لتعود إلى طريقة 3.0.33 كما هي وتقارن السرعة على الحلقة نفسها.",
                    u.rust
                ) { u.rust = it; s.rust = it }
                val info = remember { com.abdulrahman.hardsubocr.core.RustLetters.info }
                Hint(info ?: "مكتبة Rust غير متاحة على هذا الجهاز: يعمل Kotlin.")
            }
            SettingsCard("المعالج الرسومي") {
                SwitchRow(
                    "تسريع Vulkan",
                    "التحليل يعمل على معالج جوالك الرسومي (Adreno وغيره) عبر تعريفه. يُقارن بالمعالج المركزي بكسلًا بكسل، وأي اختلاف يوقفه.",
                    u.gpu
                ) { u.gpu = it; s.gpu = it }
                Spacer(Modifier.height(6.dp))
                LiquidButton(onClick = { vm.testGpu() }, enabled = !vm.gpuTesting, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                    Text(if (vm.gpuTesting) "جارٍ الاختبار…" else "اختبار المعالج الرسومي")
                }
                val gpu = vm.gpuTest
                ResultLine(gpu, ok = gpu != null && !gpu.contains("✖") && !gpu.contains("⚠"))
            }
        }

        SettingsPage.BACKGROUND -> BackgroundPage(vm)

        SettingsPage.MERGE -> SettingsCard("طريقة الدمج") {
            ChoiceList(
                listOf(
                    ChoiceItem(Choice.AUTO, vm.mergeLabel(Choice.AUTO), "Lens وVision: دمج التكرار. Gemini وOpenRouter والنماذج المحلية: دمج الانقسام فقط."),
                    ChoiceItem(Choice.PRO, vm.mergeLabel(Choice.PRO), "يجمع المقاطع المتتالية المتطابقة تقريبًا (90% فأكثر) التي يفصلها أقل من ثلث ثانية في ترجمة واحدة"),
                    ChoiceItem(Choice.STRICT_OR_PRECISE, vm.mergeLabel(Choice.STRICT_OR_PRECISE), "يجمع فقط مقطعين متلاصقين بالنص نفسه (ترجمة انقسمت إلى صورتين)، ولا يدمج نصين مختلفين أبدًا"),
                    ChoiceItem(Choice.NONE, vm.mergeLabel(Choice.NONE), "كل صورة ترجمة مستقلة بتوقيتها، حتى لو تكرر النص")
                ),
                u.merge
            ) { u.merge = it; s.mergeChoice = it }
        }

        SettingsPage.SRT -> {
            SettingsCard(null) {
                SwitchRow("UTF-8 مع BOM", "تحتاجه بعض برامج ويندوز لتظهر العربية صحيحة", u.bom) { u.bom = it; s.bom = it }
                SwitchRow("نهايات أسطر ويندوز (CRLF)", "لبرامج ويندوز القديمة", u.crlf) { u.crlf = it; s.crlf = it }
                SwitchRow("استبدال الملف إن وُجد", "عند الإيقاف يُحفظ باسم جديد مثل «الاسم (2).srt»", u.overwrite) { u.overwrite = it; s.overwrite = it }
            }
            SettingsCard("الترميز") {
                SwitchRow(
                    "تحويل الترميز تلقائيًا إلى UTF-8 عند الفتح",
                    "عند فتح ملف ترجمة بترميز قديم (مثل «1256: العربية Windows») يُقرأ بترميزه الصحيح ويُحفظ بصيغة UTF-8 حسب خيار BOM أعلاه. أوقفه للاحتفاظ بالترميز الأصلي عند الحفظ.",
                    u.toUtf8
                ) { u.toUtf8 = it; s.autoConvertToUtf8 = it }
                Hint("يمكنك تغيير ترميز القراءة والحفظ للملف المفتوح من المحرر عبر قائمة الأدوات ⋮ ← «الترميز»، بينما يكتب الاستخراج بصيغة UTF-8 دائمًا.")
            }
            SettingsCard("اتجاه السطر العربي") {
                Hint("يُكتب النص المستخرج صافيًا دون تعديل اتجاهه. ويمكنك تعديل الاتجاه («عكس بداية السطر ونهايته» أو «تضمين علامات اتجاه يونيكود» أو «إزالة علامات الاتجاه») من المحرر عبر قائمة الأدوات ⋮ ← «اتجاه النص».")
            }
        }

        SettingsPage.LENS -> SettingsCard(null) {
            OutlinedTextField(
                u.region, { u.region = it; s.lensRegion = it },
                label = { Text("رمز الدولة") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Hint("رمز الدولة الذي يُرسل مع كل طلب (الافتراضي US). لغة القراءة تُضبط تلقائيًا من «لغة الترجمة» في الشاشة الرئيسية.")
        }

        SettingsPage.CACHE -> {
            val cacheLabel = remember(vm.settingsVersion) { vm.cacheSizeLabel() }
            SettingsCard(null) {
                SwitchRow("استئناف المهام المتوقفة", "كل صورة تُقرأ تُحفظ فورًا، فإذا توقفت المهمة تكمل من حيث وقفت دون قراءة ما تم. مع Lens وVision تُمسح القراءات حين تكتمل المهمة، فتشغيل الفيديو نفسه مرة أخرى يقرؤه من جديد.", u.resume) { u.resume = it; s.resume = it }
            }
            SettingsCard("الذاكرة المؤقتة") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الحجم: $cacheLabel", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    LiquidButton(onClick = { vm.clearResumeCache() }, material = GlassMaterial.Clear, minHeight = 40.dp) { Text("مسح") }
                }
                Spacer(Modifier.height(6.dp))
                Hint("تنظيف تلقائي: تُحذف ذاكرة أي مهمة لم تُستخدم 30 يومًا، ولا يتجاوز المجموع 64 MB (الأقدم أولًا). وتُحذف الإطارات المؤقتة لأي مهمة لم تكتمل.")
            }
        }

        SettingsPage.DIAG -> {
            val diagLabel = remember(vm.settingsVersion, vm.diagnostics) { vm.diagSizeLabel() }
            val context = LocalContext.current
            val saveDiag = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { vm.saveDiagnostics(it) }
            SettingsCard(null) {
                SwitchRow(
                    "تسجيل خطوات المعالجة",
                    "ملف نصي على جهازك: مراحل كل مهمة، والأخطاء بتفاصيلها، والانهيارات، ومعلومات الجهاز والذاكرة. لا يُسجَّل أي مفتاح API، ولا يُرسل شيء إلا إذا أرسلته أنت.",
                    vm.diagnostics
                ) { vm.setDiagnosticsOn(it) }
            }
            SettingsCard("الملف") {
                Text("الحجم: $diagLabel", style = MaterialTheme.typography.bodyLarge)
                Hint("يُحتفظ بآخر 3 MB تقريبًا")
                Spacer(Modifier.height(10.dp))
                RowSpaced {
                    LiquidButton(onClick = { saveDiag.launch(vm.diagFileName()) }, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) { Text("💾 حفظ") }
                    LiquidButton(onClick = { vm.shareDiagnostics(context) }, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) { Text("↗ إرسال") }
                    LiquidButton(onClick = { vm.clearDiagnostics() }, material = GlassMaterial.Clear, minHeight = 42.dp) { Text("مسح") }
                }
            }
        }

        SettingsPage.ABOUT -> SettingsCard(null) {
            Text("HardSub Arabic OCR — Android ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Hint(
                "يستخرج الترجمة المدمجة في الفيديو ويحوّلها إلى ملف SRT. " +
                    "يكتشف الترجمة في الفيديو مباشرة بطريقة مصمَّمة للخط العربي، ثم يقرأ النص بالمحرك الذي تختاره: " +
                    "Google Lens أو Google Cloud Vision أو Gemini أو OpenRouter، أو نموذج محلي تختاره يعمل على جوالك. ويقرأ أيضًا مجلدات صور الترجمة التي تحمل أسماؤها التوقيت (كما يحفظها VideoSubFinder)."
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "مفاتيح API محفوظة مشفّرة على جهازك، ولا تُرسل إلا إلى الخدمة التي تختارها.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(12.dp))
            CommunityLink()
            Spacer(Modifier.height(12.dp))
            val context = LocalContext.current
            if (remember { com.abdulrahman.hardsubocr.ui.theme.AppFonts.family(context) } != null) {
                Hint("خط التطبيق: ثمانية سانس (thmanyah sans)، © ثمانية للنشر والتوزيع، مستخدم وفق ترخيصه.")
            }
            // 3.0.39: the whole liquid glass is a port of bilalgursen/liquid-glass (MIT)
            Hint("الزجاج السائل في التطبيق كله (الشريط والزر الرئيسي وعدسة كل اختيار ومفاتيح التشغيل): نقلٌ لمشروع liquid-glass للمطوّر Bilal Abdullah Gürşen ‏(ترخيص MIT) — مظلّله وأرقامه ونوابضه — إلى محرك رسوم أندرويد.")
            Spacer(Modifier.height(8.dp))
            // 3.0.28: the video player brings GPL-3.0 binaries; the app is distributed under GPL-3.0
            Hint(
                "مشغّل الفيديو في قسم التحرير ومنطقة الترجمة: libmpv-android ‏(mpv ‏0.41، FFmpeg ‏8.1، libass، HarfBuzz، FriBidi، FreeType، fontconfig)، " +
                    "وملفاته المبنية مرخّصة بـ GPL-3.0، فهذا التطبيق موزّع بترخيص GNU GPL-3.0، وكوده في github.com/Nassr199/OCR."
            )
            Hint("أدوات الاتجاه والاستبدال المتعدد والبحث والاستبدال منقولة عن Subtitle Edit (Nikolaj Olsson).")
        }
    }
}

/** The Telegram community the app is dedicated to. */
private const val COMMUNITY_URL = "https://t.me/+VmmcTEGcuRwlUc-X"

/**
 * The dedication, as a quiet link: a soft box in the app's colour with a small ↖ (an outward arrow,
 * mirrored for Arabic). A tap opens the community in Telegram, or in the browser without it.
 */
@Composable
private fun CommunityLink() {
    val uri = LocalUriHandler.current
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(primary.copy(alpha = 0.10f), shape)
            .clickable(onClickLabel = "فتح مجتمع «استخراج الترجمة» على تيليجرام", role = Role.Button) {
                runCatching { uri.openUri(COMMUNITY_URL) }
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            swashTitle("مُهدى إلى مجتمع «استخراج الترجمة» على تيليجرام"),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = primary
        )
        Spacer(Modifier.width(10.dp))
        Text("↖", color = primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}
