@file:OptIn(ExperimentalMaterial3Api::class)

package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.GeminiEngine
import com.abdulrahman.hardsubocr.core.ModelInfo
import com.abdulrahman.hardsubocr.core.OpenRouterEngine
import com.abdulrahman.hardsubocr.core.ReadingWay
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.core.ThinkingLevel
import com.abdulrahman.hardsubocr.core.VisionEngine
import com.abdulrahman.hardsubocr.core.isClassicOcr
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

fun engineName(e: EngineKind) = when (e) {
    EngineKind.LENS -> "Google Lens"
    EngineKind.VISION -> "Google Vision"
    EngineKind.GEMINI -> "Gemini"
    EngineKind.OPENROUTER -> "OpenRouter"
    EngineKind.LOCAL -> "النموذج المحلي"
}

// ============================================================================ engine card

@Composable
fun EngineCard(vm: MainViewModel, enabled: Boolean, modifier: Modifier = Modifier) {
    SectionCard("محرك القراءة", "🔎", modifier) {
        val engines = listOf(EngineKind.LENS, EngineKind.VISION, EngineKind.GEMINI, EngineKind.OPENROUTER, EngineKind.LOCAL)
        LiquidTiles(
            listOf(
                // 3.0.29: each engine on a tile of its own colours (the app's marks, not the services' logos)
                TileSpec("⚡", "Google Lens", "دون مفتاح", icon = AppIcons.EngineLens, mark = Color(0xFFFFB547) to Color(0xFFF2663B)),
                TileSpec("👁", "Google Vision", "Cloud Vision API", icon = AppIcons.EngineVision, mark = Color(0xFF4CC3F7) to Color(0xFF3F51D9)),
                TileSpec("✨", "Gemini", "Google AI Studio", badge = "Gemini 4", icon = AppIcons.EngineAi, mark = Color(0xFFB18CFF) to Color(0xFFE0458F)),
                TileSpec("🌐", "OpenRouter", "نماذج من شركات عدة", icon = AppIcons.Globe, mark = Color(0xFF7D8CA3) to Color(0xFF3B4658)),
                // 3.0.46: a model the user brings in, read on the phone (or a server of theirs)
                TileSpec("🧠", "محلي", "نموذج يعمل على جهازك", icon = AppIcons.EngineLocal, mark = Color(0xFF4FD1A5) to Color(0xFF13806A))
            ),
            selected = engines.indexOf(vm.engine),
            enabled = enabled,
            spanLast = true
        ) { vm.chooseEngine(engines[it]) }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            targetState = vm.engine,
            transitionSpec = {
                (fadeIn(tween(Motion.NORMAL, delayMillis = 60)) togetherWith fadeOut(tween(Motion.FAST)))
                    .using(SizeTransform(clip = false))
            },
            label = "enginePanel"
        ) { e ->
            Column(Modifier.fillMaxWidth()) {
                when (e) {
                    EngineKind.LENS -> {
                        CheckLine("لا يحتاج إلى مفتاح API أو حساب")
                        CheckLine("اتصال مباشر بخدمة Google Lens، مع قراءة عدة صور في الوقت نفسه")
                        CheckLine("يُبقي النص كما يظهر: الأسطر وشرطات الحوار وعلامات الترقيم والتشكيل")
                        PictureChoice(vm, enabled, EngineKind.LENS)
                        UnreadChoice(vm, enabled, "Google Lens")
                    }
                    EngineKind.VISION -> VisionPanel(vm, enabled)
                    EngineKind.GEMINI -> AiPanel(vm, enabled, gemini = true)
                    EngineKind.OPENROUTER -> AiPanel(vm, enabled, gemini = false)
                    EngineKind.LOCAL -> LocalPanel(vm, enabled)
                }
            }
        }
    }
}

/**
 * 3.0.52: what the engine is given of an Arabic subtitle: its letters, told from the scene on the phone
 * ([com.abdulrahman.hardsubocr.core.PageReader]), or the picture as it is.
 */
@Composable
private fun PictureChoice(vm: MainViewModel, enabled: Boolean, e: EngineKind) {
    if (vm.subLang != SubLang.ARABIC) return
    val classic = e.isClassicOcr
    val way = if (classic) vm.readingClassic else vm.readingAi
    Spacer(Modifier.height(12.dp))
    SectionLabel("معالجة الصورة")
    val letters = ReadingWay.LETTERS to "عزل النص"; val picture = ReadingWay.PICTURE to "الصورة الأصلية"
    Segmented(if (classic) listOf(letters, picture) else listOf(picture, letters), way, enabled) { vm.chooseReading(classic, it) }
    Hint(
        when {
            way == ReadingWay.PICTURE -> "تُرسل الصورة كما هي، بلا معالجة، وطلب واحد لكل صورة. للترجمة الواضحة العالية الدقة."
            classic -> "تُفصل حروف الترجمة عن المشهد على جهازك، ويقرؤها Google، ويقرؤها معه قارئ عربي داخل التطبيق. إذا اختلفا يُنظر إلى السطر من جوانب أخرى، ويُختار النص الذي ترجّحه القراءات كلها. للخلفيات المزدحمة والخطوط الملوّنة." +
                (if (e == EngineKind.VISION) " بلغت الطلبات في القياس من 40 إلى 60 طلبًا لكل 100 سطر، وتزيد نسبتها في المجلد الصغير ومع الصور التي لا ترجمة فيها." else "")
            else -> "تُفصل حروف الترجمة عن المشهد على جهازك، وتُرسل إلى النموذج صورةً ثانية مع الصورة الأصلية. للخلفيات المزدحمة والخطوط الملوّنة، ويزيد معها عدد الرموز المحتسبة لكل صورة."
        },
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )
}

/** 3.0.61: what becomes of a picture a classic engine reads nothing in ([com.abdulrahman.hardsubocr.core.Unread]). */
@Composable
private fun UnreadChoice(vm: MainViewModel, enabled: Boolean, engine: String) {
    Spacer(Modifier.height(10.dp))
    SwitchRow(
        "إبقاء السطر غير المقروء",
        "إذا لم يجد $engine نصًا في صورة، يُكتب مكانها سطر «-» بتوقيتها نفسه بدل تجاهلها، لتكتب نصه في المحرر وصورته أمامك. يشمل الحوار والأسطر العليا ونصوص الشاشة.",
        vm.markUnread, enabled = enabled
    ) { vm.chooseMarkUnread(it) }
}

// ============================================================================ Google Vision

@Composable
private fun VisionPanel(vm: MainViewModel, enabled: Boolean) {
    KeyPanel(
        vm, EngineKind.VISION, enabled,
        placeholder = "AIza…",
        steps = listOf(
            "افتح Google Cloud Console واختر مشروعًا (أو أنشئ واحدًا).",
            "فعّل «Cloud Vision API» من APIs & Services ← Library.",
            "تأكد أن الفوترة (Billing) مفعّلة للمشروع؛ تطلبها Google Cloud لهذه الخدمة.",
            "من Credentials ← Create credentials ← API key، ويُفضّل تقييد المفتاح بـ Cloud Vision API.",
            "الصق المفتاح هنا ثم اضغط «اختبار»."
        ),
        linkLabel = "فتح Google Cloud Console",
        linkUrl = "https://console.cloud.google.com/apis/library/vision.googleapis.com",
        testable = true
    )
    Spacer(Modifier.height(12.dp))
    Label("نوع الكشف", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(6.dp))
    Segmented(
        listOf(true to "نص كامل", false to "نص متفرق"),
        vm.visionDocument,
        enabled = enabled
    ) { vm.chooseVisionDocument(it) }
    Hint(
        if (vm.visionDocument) "DOCUMENT_TEXT_DETECTION: يعطي درجة ثقة لكل كلمة، وهو المناسب للترجمة. السعر نفسه."
        else "TEXT_DETECTION: مصمَّم للنص القليل داخل الصور، وقد تفوته بعض الأسطر.",
        Modifier.padding(top = 6.dp, start = 4.dp)
    )
    Spacer(Modifier.height(12.dp))
    Label("نموذج القراءة", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(6.dp))
    Segmented(
        listOf(VisionEngine.NEWEST to "الأحدث", "" to "المستقر"),
        vm.visionModel,
        enabled = enabled
    ) { vm.chooseVisionModel(it) }
    Hint(
        if (vm.visionModel.isEmpty()) "النموذج الذي تستخدمه Google افتراضيًا (builtin/stable)."
        else "نموذج تحدّثه Google أسبوعيًا (builtin/weekly)، وكان الأدق في القياس. إن لم يتوفر لحسابك أكمل التطبيق بالمستقر وذكر ذلك في التقرير.",
        Modifier.padding(top = 6.dp, start = 4.dp)
    )
    Spacer(Modifier.height(10.dp))
    CheckLine("يُبقي النص كما يظهر: الأسطر وشرطات الحوار وعلامات الترقيم والتشكيل")
    CheckLine("يحفظ بجانب ملف الترجمة تقريرًا بما قُرئ من كل صورة")
    PictureChoice(vm, enabled, EngineKind.VISION)
    UnreadChoice(vm, enabled, "Google Vision")
    Spacer(Modifier.height(6.dp))
    Hint(
        "التسعير من Google: أول 1000 طلب كل شهر بلا تكلفة، ثم 1.50$ لكل 1000 طلب.",
        Modifier.padding(top = 4.dp, start = 4.dp)
    )
}

// ============================================================================ Gemini / OpenRouter

private val thinkingOptions = listOf(
    ThinkingLevel.MINIMAL to "أدنى",
    ThinkingLevel.LOW to "منخفض",
    ThinkingLevel.MEDIUM to "متوسط",
    ThinkingLevel.HIGH to "عالٍ",
    ThinkingLevel.DEFAULT to "تلقائي"
)

private fun thinkingHint(t: ThinkingLevel): String = when (t) {
    ThinkingLevel.MINIMAL -> "الأسرع والأقل تكلفة، وتوصي به Google للاستخراج بالجملة. Gemini 4 و3.8 Flash لا يدعمانه فيعملان بـ«منخفض»."
    ThinkingLevel.LOW -> "تفكير قصير قبل الإجابة: أبطأ قليلًا وأعلى تكلفة."
    ThinkingLevel.MEDIUM -> "أبطأ وأعلى تكلفة."
    ThinkingLevel.HIGH -> "الأبطأ والأعلى تكلفة."
    ThinkingLevel.DEFAULT -> "مستوى النموذج المختار نفسه (في Gemini 4 Hydrogen وNeon: عالٍ)."
}

/**
 * Gemini and OpenRouter: one panel — key, model, thinking level, what they are given to read ([PictureChoice]). Both read
 * the same way (AiRecipe); only the key and the model list differ.
 */
@Composable
private fun AiPanel(vm: MainViewModel, enabled: Boolean, gemini: Boolean) {
    if (gemini) {
        KeyPanel(
            vm, EngineKind.GEMINI, enabled,
            placeholder = "AIza…",
            steps = listOf(
                "افتح Google AI Studio وسجّل الدخول بحساب Google.",
                "اضغط «Create API key» واختر مشروعًا.",
                "الصق المفتاح هنا ثم اضغط «حفظ»."
            ),
            linkLabel = "فتح Google AI Studio",
            linkUrl = "https://aistudio.google.com/apikey",
            testable = true
        )
    } else {
        KeyPanel(
            vm, EngineKind.OPENROUTER, enabled,
            placeholder = "sk-or-…",
            steps = listOf(
                "افتح openrouter.ai وسجّل الدخول.",
                "من Keys اضغط «Create Key».",
                "الصق المفتاح هنا ثم اضغط «حفظ»."
            ),
            linkLabel = "فتح OpenRouter Keys",
            linkUrl = "https://openrouter.ai/keys",
            testable = true
        )
    }

    Spacer(Modifier.height(14.dp))
    ModelPicker(
        vm, enabled,
        models = if (gemini) GeminiEngine.MODELS else OpenRouterEngine.MODELS,
        selected = if (gemini) vm.geminiModel else vm.openRouterModel
    )

    Spacer(Modifier.height(14.dp))
    SectionLabel("مستوى التفكير")
    Segmented(thinkingOptions, vm.thinking, enabled) { vm.chooseThinking(it) }
    Hint(thinkingHint(vm.thinking), Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp))
    PictureChoice(vm, enabled, if (gemini) EngineKind.GEMINI else EngineKind.OPENROUTER)
}

// ============================================================================ API key

private fun masked(key: String): String =
    if (key.length <= 10) "••••••" else key.take(4) + "••••••••" + key.takeLast(4)

/**
 * Key setup for one engine: a saved key shows as a masked line with «اختبار / تغيير / حذف»;
 * no key shows the field, paste/save and a short "how to get a key" guide with a link.
 */
@Composable
private fun KeyPanel(
    vm: MainViewModel,
    e: EngineKind,
    enabled: Boolean,
    placeholder: String,
    steps: List<String>,
    linkLabel: String,
    linkUrl: String,
    testable: Boolean
) {
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val saved = remember(vm.keyVersion, e) { vm.savedKey(e) }
    var editing by remember(vm.keyVersion, e) { mutableStateOf(saved.isBlank()) }
    var showKey by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showGuide by remember(e) { mutableStateOf(saved.isBlank()) }
    val key = vm.keyOf(e)

    SectionLabel("مفتاح API")
    AnimatedContent(
        targetState = editing || saved.isBlank(),
        transitionSpec = { (fadeIn(tween(Motion.NORMAL)) togetherWith fadeOut(tween(Motion.FAST))).using(SizeTransform(clip = false)) },
        label = "key"
    ) { edit ->
        if (!edit) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Label("مفتاح محفوظ ومشفّر", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(masked(saved), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = { editing = true }, enabled = enabled) { Label("تغيير") }
                IconButton(onClick = { confirmDelete = true }, enabled = enabled) {
                    Icon(Icons.Filled.Delete, "حذف المفتاح", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { vm.setKey(e, it) },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) { Icon(Icons.Filled.Lock, contentDescription = if (showKey) "إخفاء" else "إظهار") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = fieldStyle()
                )
                Spacer(Modifier.height(8.dp))
                RowSpaced {
                    LiquidButton(
                        onClick = {
                            val t = clipboard.getText()?.text?.trim().orEmpty()
                            if (t.isEmpty()) vm.message = "الحافظة لا تحتوي على نص." else vm.setKey(e, t)
                        },
                        enabled = enabled,
                        material = GlassMaterial.Clear,
                        minHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    ) { IconText(AppIcons.Paste, "لصق") }
                    LiquidButton(
                        onClick = {
                            if (key.isBlank()) vm.message = "الصق المفتاح أولاً"
                            else {
                                vm.saveKeys(); editing = false
                                if (testable) vm.testKey()
                            }
                        },
                        enabled = enabled,
                        material = GlassMaterial.Tinted,
                        minHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    ) { IconText(AppIcons.Save, "حفظ") }
                    if (saved.isNotBlank()) TextButton(onClick = { vm.setKey(e, saved); editing = false }) { Label("إلغاء") }
                }
            }
        }
    }

    if (testable && saved.isNotBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            TextButton(onClick = { vm.testKey() }, enabled = enabled && !vm.keyTesting) {
                if (vm.keyTesting) Label("جارٍ الاختبار…") else IconText(AppIcons.Done, "اختبار المفتاح")
            }
            if (vm.keyTesting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        val t = vm.keyTest?.takeIf { it.engine == e }
        ResultLine(t?.text, t?.ok == true)
    }

    // short guide, open by default only while there is no key
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { showGuide = !showGuide }
            .padding(top = 6.dp, bottom = 2.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            (if (showGuide) "▾ " else "▸ ") + "طريقة الحصول على المفتاح",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
        )
    }
    AnimatedVisibility(
        visible = showGuide,
        enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
        exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp)) {
            for ((i, s) in steps.withIndex()) {
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text("${i + 1}.", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp))
                    Hint(s, Modifier.weight(1f))
                }
            }
            TextButton(onClick = { runCatching { uri.openUri(linkUrl) } }) { Label("↗ $linkLabel") }
        }
    }

    if (confirmDelete) {
        LiquidDialog(
            onDismissRequest = { confirmDelete = false },
            title = swashTitle("حذف المفتاح؟"),
            description = "سيُحذف مفتاح ${engineName(e)} من هذا الجهاز. يمكنك لصقه مرة أخرى في أي وقت.",
            actions = listOf(
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmDelete = false },
                LiquidDialogAction("حذف", DialogActionStyle.Destructive) { confirmDelete = false; vm.deleteKey(e) }
            )
        )
    }
}

// ============================================================================ model picker

/**
 * The chosen model on one line, with «تغيير». The list opens below it: current models by family
 * (Gemini 4, Gemini 3), the account's other models after «تحديث من حسابك», and a typed name.
 * Choosing closes the list again.
 */
@Composable
private fun ModelPicker(vm: MainViewModel, enabled: Boolean, models: List<ModelInfo>, selected: String) {
    var open by remember { mutableStateOf(selected.isBlank()) }
    var custom by remember { mutableStateOf(false) }
    var showExtras by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val extras = vm.extraModels()
    val chosen = models.firstOrNull { it.id == selected }
    val choose: (String) -> Unit = { vm.chooseModel(it); open = false; custom = false }

    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionLabel("النموذج", Modifier.weight(1f))
        if (open) {
            if (vm.loadingModels) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            TextButton(onClick = { vm.fetchModels() }, enabled = enabled && !vm.loadingModels) {
                Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                Label("تحديث من حسابك", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (selected.isNotBlank()) {
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                .clickable(enabled = enabled) { open = !open }
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(chosen?.name ?: selected, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val note = chosen?.note ?: if (selected in extras) "من نماذج حسابك" else "اسم أُدخل يدويًا"
                Hint(note, maxLines = 2)
                if (chosen == null || chosen.id != chosen.name) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(selected, fontSize = 11.sp, lineHeight = 15.sp, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            TextButton(onClick = { open = !open }, enabled = enabled) { Label(if (open) "إغلاق" else "تغيير") }
        }
    }

    AnimatedVisibility(
        visible = open,
        enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
        exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            var family = ""
            for (m in models) {
                if (m.family != family) {
                    family = m.family
                    Text(
                        family, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp)
                    )
                }
                ModelRow(m.name, m.id, m.note, m.id == selected, enabled) { choose(m.id) }
            }

            if (extras.isNotEmpty()) {
                TextButton(onClick = { showExtras = !showExtras }) {
                    Label((if (showExtras) "▾ " else "▸ ") + "نماذج أخرى في حسابك (${extras.size})")
                }
                AnimatedVisibility(
                    visible = showExtras,
                    enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
                    exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
                ) {
                    Column {
                        if (extras.size > 20) {
                            OutlinedTextField(
                                value = filter, onValueChange = { filter = it }, singleLine = true,
                                placeholder = { Text("بحث…") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                                textStyle = fieldStyle()
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        val shown = extras.filter { filter.isBlank() || it.contains(filter.trim(), ignoreCase = true) }
                        for (id in shown.take(60)) ModelRow(id, id, null, id == selected, enabled) { choose(id) }
                        if (shown.size > 60) Hint("و" + Words.count(shown.size - 60, "نموذج آخر", "نموذجان آخران", "نماذج أخرى", "نموذجًا آخر", "نموذج آخر") + " — اكتب جزءًا من الاسم للبحث", Modifier.padding(start = 8.dp))
                    }
                }
            }

            TextButton(onClick = { custom = !custom }) { Label((if (custom) "▾ " else "▸ ") + "كتابة اسم نموذج") }
            AnimatedVisibility(
                visible = custom,
                enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
                exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
            ) {
                OutlinedTextField(
                    value = selected,
                    onValueChange = { vm.chooseModel(it.trim()) },
                    singleLine = true,
                    enabled = enabled,
                    label = { Text("اسم النموذج كما في الـ API") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = fieldStyle()
                )
            }
        }
    }
}

@Composable
private fun ModelRow(name: String, id: String, note: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        if (selected) scheme.primaryContainer.copy(alpha = 0.40f) else Color.Transparent, Motion.quick(), label = "model"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) Hint(note, maxLines = 2)
            if (id != name) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(id, fontSize = 11.sp, lineHeight = 15.sp, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * 3.0.30: the key of [e] entered right in the next-step card: the field (hidden, shown on demand), paste
 * and save. Saved, the card moves on to the next step by itself (and Vision's key is tested). The card's
 * button only opened the engine card before, open already, so it seemed to do nothing.
 */
@Composable
internal fun KeyEntry(vm: MainViewModel, e: EngineKind, onGuide: () -> Unit, onCancel: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var key by remember(e) { mutableStateOf(vm.keyOf(e).trim()) }
    var show by remember { mutableStateOf(false) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(e) { runCatching { focus.requestFocus() } }
    val save = {
        if (key.isBlank()) vm.message = "الصق المفتاح أولاً"
        else {
            vm.setKey(e, key)
            vm.saveKeys()
            if (e == EngineKind.VISION) vm.testKey()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim() },
            label = { Text("مفتاح ${engineName(e)}") },
            placeholder = { Text(if (e == EngineKind.OPENROUTER) "sk-or-…" else "AIza…") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
            trailingIcon = {
                IconButton(onClick = { show = !show }) { Icon(Icons.Filled.Lock, contentDescription = if (show) "إخفاء" else "إظهار") }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            textStyle = fieldStyle()
        )
        Spacer(Modifier.height(10.dp))
        RowSpaced {
            LiquidButton(
                onClick = {
                    val c = clipboard.getText()?.text?.trim().orEmpty()
                    if (c.isEmpty()) vm.message = "الحافظة لا تحتوي على نص." else key = c
                },
                material = GlassMaterial.Clear,
                minHeight = 48.dp,
                shapeRadius = 14.dp,
                modifier = Modifier.weight(1f)
            ) { Label("لصق") }
            LiquidButton(
                onClick = save,
                enabled = key.isNotBlank(),
                material = GlassMaterial.Tinted,
                minHeight = 48.dp,
                shapeRadius = 14.dp,
                modifier = Modifier.weight(1f)
            ) { Label("حفظ", fontWeight = FontWeight.Bold) }
        }
        RowSpaced {
            TextButton(onClick = onGuide, modifier = Modifier.weight(1f)) { Label("طريقة الحصول عليه") }
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Label("إلغاء") }
        }
    }
}
