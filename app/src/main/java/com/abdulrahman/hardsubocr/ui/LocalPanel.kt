package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalAccel
import com.abdulrahman.hardsubocr.core.LocalDetail
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalPresets
import com.abdulrahman.hardsubocr.core.LocalPromptMode
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.data.LocalModelStore
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

/**
 * 3.0.46: the «محلي» engine — a model the user brings in. Where it runs (on the phone, or on a server of theirs),
 * which model, how big a picture it sees, what it is told, the cross-check, and a test that reads a line the app
 * draws. Built from the same pieces as the other engines' panels (SectionLabel, Segmented, ChoiceList, SwitchRow,
 * LiquidButton, ResultLine, LiquidDialog).
 */
@Composable
internal fun LocalPanel(vm: MainViewModel, enabled: Boolean) {
    val l = vm.local
    val busy = l.work != null
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l.importPicked(it) }
    var linkDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<LocalModel?>(null) }

    if (l.models.isEmpty() && l.download == null) {
        CheckLine("يقرأ على جوالك نفسه: بلا إنترنت ولا مفتاح ولا تكلفة لكل صورة")
        CheckLine("تختار النموذج بنفسك وتغيّره متى شئت: نموذج جاهز، أو ملفات GGUF من جوالك")
        CheckLine("يقرأ كما يقرأ Gemini وOpenRouter: الصورة الأصلية، والتنظيف والدمج نفسهما")
        Spacer(Modifier.height(10.dp))
    }

    // ---------------------------------------------------------------- where it runs
    SectionLabel("مكان التشغيل")
    if (LlmNative.available) {
        Segmented(listOf(LocalRuntime.DEVICE to "على الجوال", LocalRuntime.SERVER to "على خادم"), l.runtime, enabled) { l.chooseRuntime(it) }
        Hint(
            if (l.runtime == LocalRuntime.DEVICE) "يعمل النموذج على الجوال في عملية خاصة به: إن انهار أو أغلقه النظام لم يتوقف التطبيق. يُحمَّل في أول صورة من كل مهمة، ثم تُقرأ الصور واحدة بعد الأخرى، ويُغلق في نهاية المهمة لتعود ذاكرته إلى الجوال."
            else "يقرأ النموذج على جهاز آخر في شبكتك أو في Termux على الجوال نفسه: خادم llama.cpp ‏(llama-server) أو LM Studio أو Ollama، بواجهة OpenAI المتوافقة.",
            Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
        )
    } else {
        Hint("هذا الجوال لا يشغّل النماذج داخل التطبيق (يحتاج معالجًا 64 بت ARM64)، فيقرأ النموذج على خادم في شبكتك.", Modifier.padding(start = 4.dp, end = 4.dp))
    }
    Spacer(Modifier.height(14.dp))

    if (l.runtime == LocalRuntime.DEVICE) {
        DeviceModels(vm, enabled, busy, onPick = { pick.launch(arrayOf("*/*")) }, onLink = { linkDialog = true }, onDelete = { confirmDelete = it })
    } else {
        ServerSetup(vm, enabled)
    }

    // ---------------------------------------------------------------- how it reads
    if (l.effective != null) ReadingOptions(vm, enabled, busy)

    if (linkDialog) LinkDialog(onDismiss = { linkDialog = false }) { a, b ->
        val err = l.downloadLinks(a, b)
        if (err == null) linkDialog = false
        err
    }
    confirmDelete?.let { victim ->
        LiquidDialog(
            onDismissRequest = { confirmDelete = null },
            title = swashTitle("حذف النموذج؟"),
            description = "سيُحذف «${victim.name}» وملفاه (${LocalModelStore.gb(victim.totalBytes)}) من هذا الجوال. يمكنك إضافته مرة أخرى في أي وقت.",
            actions = listOf(
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmDelete = null },
                LiquidDialogAction("حذف", DialogActionStyle.Destructive) { confirmDelete = null; l.delete(victim) }
            )
        )
    }
}

/** What the model is told, the cross-check, and the model test: for the model on the phone or on the server. */
@Composable
private fun ReadingOptions(vm: MainViewModel, enabled: Boolean, busy: Boolean) {
    val l = vm.local
    val m = l.effective ?: return
    Spacer(Modifier.height(14.dp))
    SectionLabel("التعليمات")
    val preset = LocalPresets.find(m.preset)
    Segmented(
        listOf(LocalPromptMode.AS_WRITTEN to "كما كُتبت", LocalPromptMode.BARE to "بلا تشكيل", LocalPromptMode.CUSTOM to "مخصّصة"),
        l.promptMode, enabled
    ) { l.choosePrompt(it) }
    Hint(
        when (l.promptMode) {
            LocalPromptMode.AS_WRITTEN -> when {
                // a model with one published task prompt (PaddleOCR-VL: «OCR:»)
                preset != null && preset.asWritten == preset.bare -> "تعليمة ${preset.name} المنشورة «${preset.asWritten}\u200E»: يكتب النص الذي يراه في الصورة."
                preset != null -> "تعليمات ${preset.name} نفسها: النص كما كُتب، مع التشكيل الظاهر في الصورة فقط."
                else -> "تعليمات قسم الذكاء الاصطناعي نفسها التي يُعطاها Gemini وOpenRouter: النص كما هو حرفًا بحرف، مع تشكيله."
            }
            LocalPromptMode.BARE ->
                if (preset != null && preset.asWritten == preset.bare) "لـ ${preset.name} تعليمة واحدة «${preset.asWritten}\u200E»، فلا يُطلب منه ترك التشكيل: يكتبه إن رآه."
                else "يُطلب النص بلا تشكيل." + if (preset != null) " (تعليمات ${preset.name} لذلك)" else ""
            LocalPromptMode.CUSTOM -> "تعليماتك أنت، تُرسل كما تكتبها مع كل صورة. فارغة = «كما كُتبت»."
        },
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )
    if (l.promptMode == LocalPromptMode.CUSTOM) {
        Spacer(Modifier.height(8.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = l.customPrompt,
                onValueChange = { l.setCustomPrompt(it) },
                placeholder = { Text("Transcribe the Arabic text in this image exactly as written.") },
                enabled = enabled,
                minLines = 3,
                maxLines = 8,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    SwitchRow(
        "التحقق المزدوج",
        "كما في Gemini وOpenRouter: تُقرأ كل صورة من نظرتين، وتحسم ثالثة إن اختلفتا. النموذج المحلي يعطي القراءة نفسها كلما قرأ الصورة نفسها، فالفائدة تأتي من النظرة المحسّنة وحدها، والوقت قرابة الضعف.",
        l.crossCheck,
        enabled
    ) { l.chooseCrossCheck(it) }

    // ---------------------------------------------------------------- the test
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        TextButton(onClick = { l.runTest() }, enabled = enabled && !l.testing && !busy && l.ready) {
            Text(if (l.testing) "جارٍ تجربة النموذج…" else "▶ تجربة النموذج")
        }
        if (l.testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
    }
    if (l.test == null && !l.testing) Hint("يقرأ سطرًا يرسمه التطبيق «مرحبًا بكم» بالطريقة التي تقرأ بها المهمة، ويذكر ما قرأه والوقت.", Modifier.padding(start = 4.dp, end = 4.dp))
    ResultLine(l.test?.text, l.test?.ok == true)
}

/**
 * On the phone: the models brought in, then the ways to add one (a known model in one tap, from the phone, from a
 * link) and what is coming in, then the chosen model's own settings.
 */
@Composable
private fun DeviceModels(vm: MainViewModel, enabled: Boolean, busy: Boolean, onPick: () -> Unit, onLink: () -> Unit, onDelete: (LocalModel) -> Unit) {
    val l = vm.local
    SectionLabel("النموذج")
    if (l.models.isNotEmpty()) {
        ChoiceList(
            l.models.map { ChoiceItem(it.id, it.name, modelLine(it)) },
            l.selectedId,
            enabled && !busy && !l.testing
        ) { l.choose(it) }
        Spacer(Modifier.height(4.dp))
    }

    // known models not here yet
    for (p in LocalPresets.ALL) {
        if (l.models.any { it.id == p.id } || l.download?.id == p.id) continue
        PresetRow(p, enabled && !busy && l.download == null) { l.downloadPreset(p) }
    }

    l.download?.let { d ->
        Spacer(Modifier.height(8.dp))
        val total = l.downloadTotal
        ProgressLine(
            "تنزيل ${d.name}",
            if (total > 0) "${LocalModelStore.gb(l.downloadDone)} من ${LocalModelStore.gb(total)}" else LocalModelStore.gb(l.downloadDone),
            if (total > 0) l.downloadDone.toFloat() / total else 0f,
            MaterialTheme.colorScheme.primary
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Hint("يكمل في الخلفية ويظهر في الإشعارات، ويُستأنف إن انقطع الاتصال.", Modifier.weight(1f).padding(start = 4.dp))
            TextButton(onClick = { l.cancelDownload() }) { Text("إلغاء التنزيل") }
        }
    }

    l.work?.let { w ->
        Spacer(Modifier.height(8.dp))
        ProgressLine(w, "${(l.workFraction * 100).toInt()}%", l.workFraction, MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { l.cancelWork() }) { Text("إيقاف") }
        }
    }

    l.pending?.let { p ->
        Spacer(Modifier.height(8.dp))
        val vision = p.header?.isVisionProjector == true
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            Text(if (vision) "ينقص ملف النموذج" else "ينقص ملف الرؤية (mmproj)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Hint(
                "اخترت «${p.name}»" + (p.header?.architecture?.let { " ($it)" } ?: "") + ". " +
                    if (vision) "اختر الآن ملف النموذج الذي صُنع له ملف الرؤية هذا." else "النموذج يقرأ الصور بملف رؤية يُنشر معه، واسمه غالبًا يحوي «mmproj».",
                Modifier.padding(top = 2.dp)
            )
            RowSpaced {
                LiquidButton(onClick = onPick, enabled = enabled && !busy, material = GlassMaterial.Tinted, minHeight = 40.dp, modifier = Modifier.weight(1f)) {
                    Text(if (vision) "اختيار ملف النموذج" else "اختيار ملف الرؤية")
                }
                TextButton(onClick = { l.dropPending() }) { Text("إلغاء") }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    RowSpaced {
        LiquidButton(onClick = onPick, enabled = enabled && !busy, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) {
            Text("📂 من الجوال")
        }
        LiquidButton(onClick = onLink, enabled = enabled && !busy && l.download == null, material = GlassMaterial.Clear, minHeight = 42.dp, modifier = Modifier.weight(1f)) {
            Text("🔗 من رابط")
        }
    }
    Hint(
        "النموذج ملفان بصيغة GGUF: النموذج نفسه، وملف الرؤية (mmproj) الذي يقرأ به الصور. تُقرأ ترويسة كل ملف قبل نسخه، فلا يُقبل ملف آخر، ويُحفظان داخل التطبيق ويُحذفان معه.",
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )

    // the chosen model's own settings
    val m = l.selected ?: return
    Spacer(Modifier.height(14.dp))
    val mem = l.store.totalMemory()
    if (mem > 0 && m.totalBytes * 2 > mem) {
        Hint("⚠️ ذاكرة هذا الجوال (${LocalModelStore.gb(mem)}) قليلة على «${m.name}»: قد يغلق النظام التطبيق أثناء القراءة. جرّبه أولًا.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp))
    }
    SectionLabel("يعمل على")
    Segmented(
        listOf(LocalAccel.AUTO to "تلقائي", LocalAccel.CPU to "المعالج", LocalAccel.GPU to "الرسومي", LocalAccel.NPU to "وحدة الذكاء"),
        l.accel, enabled && !l.testing
    ) { l.chooseAccel(it) }
    Hint(
        when (l.accel) {
            LocalAccel.AUTO -> "وحدة الذكاء (NPU) إن كانت في الجوال، وإلا المعالج الرسومي، وإلا المعالج المركزي. إن تعذّر تحميل النموذج على إحداها انتقل إلى التالية."
            LocalAccel.CPU -> "المعالج المركزي بأنويته السريعة: الطريقة التي قِسناها وتحققنا من قراءاتها."
            LocalAccel.GPU -> "معالج Adreno الرسومي (OpenCL) في جوالات Snapdragon. لم يُقس بعد على جوال حقيقي: «تجربة النموذج» تذكر أين عمل النموذج ووقت الصورة."
            LocalAccel.NPU -> "وحدة Hexagon في Snapdragon 8 Gen 2 فأحدث، عبر محرك كوالكوم في llama.cpp (تجريبي فيه). لم تُقس بعد على جوال حقيقي: «تجربة النموذج» تذكر أين عمل النموذج ووقت الصورة."
        } + if (l.accelFailed && l.accel == LocalAccel.AUTO) "\n⚠️ توقفت عملية النموذج على المعالج الرسومي أو وحدة الذكاء في آخر مرة، فيعمل «تلقائي» الآن على المعالج المركزي. اختر الوحدة نفسها لتجربتها مرة أخرى." else "",
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )
    Spacer(Modifier.height(12.dp))
    SectionLabel("حجم الصورة للنموذج")
    Segmented(
        listOf(LocalDetail.AUTO to "حجم النموذج", LocalDetail.FAST to "سريع", LocalDetail.BALANCED to "متوازن", LocalDetail.FINE to "دقيق"),
        m.detail, enabled && !l.testing
    ) { l.chooseDetail(it) }
    Hint(
        when (m.detail) {
            LocalDetail.AUTO -> "الحجم الذي صُمّم النموذج عليه (لكل نموذج حجمه). المقترح لأي نموذج لم نقسه."
            LocalDetail.FAST -> "صورة أصغر: نحو نصف وقت «متوازن»، لكنه أخطأ في حروف أكثر حين قِسناه بنموذج نقطة على 24 صورة من حلقات حقيقية."
            LocalDetail.BALANCED -> "في قياسنا بنموذج نقطة على 24 صورة من حلقات حقيقية كان الأدق نسبة إلى وقته، ولم يكتب نصًا في صورة بلا ترجمة."
            LocalDetail.FINE -> "صورة أكبر للخط الصغير جدًا: نحو ثلاثة أضعاف وقت «متوازن». في قياسنا صحّح كلمة، لكنه كتب جملة في صورة بلا ترجمة."
        },
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { onDelete(m) }, enabled = enabled && !busy && !l.testing) {
            Text("حذف النموذج من الجوال", color = MaterialTheme.colorScheme.error)
        }
    }
}

/** A known model to download in one tap: its name, what it is, size and licence. */
@Composable
private fun PresetRow(p: LocalPresets.Preset, enabled: Boolean, onDownload: () -> Unit) {
    val uri = LocalUriHandler.current
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.EngineLocal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(swashTitle(p.name), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Hint("${p.note} · ${LocalModelStore.gb(p.totalBytes)} · ${p.licence}")
            }
        }
        RowSpaced {
            LiquidButton(onClick = onDownload, enabled = enabled, material = GlassMaterial.Tinted, minHeight = 40.dp, modifier = Modifier.weight(1f)) {
                Text("⬇ تنزيل (${LocalModelStore.gb(p.totalBytes)})")
            }
            TextButton(onClick = { runCatching { uri.openUri(p.model.url.substringBefore("/resolve/")) } }) { Text("↗ صفحته") }
        }
    }
}

/** On a server: its address, the model's name there and what kind of model it is. */
@Composable
private fun ServerSetup(vm: MainViewModel, enabled: Boolean) {
    val l = vm.local
    SectionLabel("الخادم")
    // Arabic labels on the right, the address and the name typed left to right
    val ltr = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
    OutlinedTextField(
        value = l.serverUrl, onValueChange = { l.changeServerUrl(it) },
        label = { Text("عنوان الخادم") }, placeholder = { Text("http://192.168.1.5:8080", style = ltr) },
        singleLine = true, enabled = enabled, shape = RoundedCornerShape(16.dp), textStyle = ltr,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = l.serverModel, onValueChange = { l.changeServerModel(it) },
        label = { Text("اسم النموذج في الخادم (اختياري)") },
        singleLine = true, enabled = enabled, shape = RoundedCornerShape(16.dp), textStyle = ltr,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = l.serverKey, onValueChange = { l.changeServerKey(it) },
        label = { Text("مفتاح الخادم (اختياري)") },
        singleLine = true, enabled = enabled, shape = RoundedCornerShape(16.dp), textStyle = ltr,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth()
    )
    Hint("مثال لتشغيل الخادم في Termux أو على حاسوبك:", Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp, bottom = 4.dp))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            "llama-server -m model.gguf --mmproj mmproj.gguf --host 0.0.0.0 --port 8080",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
    Hint(
        "عنوان http يُرسل الصور داخل شبكتك بلا تشفير؛ استخدمه في شبكة تثق بها. المفتاح يُحفظ مشفّرًا.",
        Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
    )
    Spacer(Modifier.height(12.dp))
    SectionLabel("نوع النموذج")
    ChoiceList(
        LocalPresets.ALL.map { ChoiceItem(it.id, it.name, "تعليماته الخاصة") } + ChoiceItem("", "نموذج آخر", "تعليمات قسم الذكاء الاصطناعي نفسها"),
        l.serverPreset,
        enabled
    ) { l.chooseServerPreset(it) }
}

/** Two links, the model and its vision file. [onSubmit] returns an error in words, or null when started. */
@Composable
private fun LinkDialog(onDismiss: () -> Unit, onSubmit: (String, String) -> String?) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("تنزيل نموذج من رابط"),
        description = "رابطان مباشران بـ https: ملف النموذج، وملف الرؤية (mmproj). روابط صفحات Hugging Face تُحوَّل إلى روابط الملفات تلقائيًا.",
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { onDismiss() },
            LiquidDialogAction("تنزيل", DialogActionStyle.Solid) { err = onSubmit(a, b) }
        )
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxWidth().heightIn(min = 0.dp)) {
                OutlinedTextField(
                    value = a, onValueChange = { a = it; err = null }, singleLine = true,
                    placeholder = { Text("https://…/model-Q4_K_M.gguf") }, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = b, onValueChange = { b = it; err = null }, singleLine = true,
                    placeholder = { Text("https://…/mmproj-f16.gguf") }, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/**
 * One line under a model's name: what its header says and its size. Right to left, each part in its own direction
 * («765 م.ب» stays whole beside «qwen35 · Q4_K_M»).
 */
private fun modelLine(m: LocalModel): String =
    "\u200F" + listOf(LocalModelStore.gb(m.totalBytes), m.arch.ifEmpty { null }, m.quant.ifEmpty { null }, LocalPresets.find(m.preset)?.licence)
        .filterNotNull().joinToString(" · ") { "\u2068$it\u2069" }
