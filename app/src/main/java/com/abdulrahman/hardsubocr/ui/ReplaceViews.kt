package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilledTonalIconButton
import com.abdulrahman.hardsubocr.ui.theme.Good
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.FindReplace
import com.abdulrahman.hardsubocr.core.MultiReplace
import com.abdulrahman.hardsubocr.core.NetRegex
import com.abdulrahman.hardsubocr.core.SeRegex
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 3.0.28: the multiple replace rules, kept in the app's files as Subtitle Edit keeps them in its settings. */
object ReplaceRules {
    private const val FILE = "multiple_replace.json"

    /** The rules; none yet: one empty category, as Subtitle Edit starts (AddDefaultCategoryIfNone). */
    fun load(ctx: Context): List<MultiReplace.Category> =
        runCatching { File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()?.let { MultiReplace.fromJson(it) } }.getOrNull()
            ?.takeIf { it.isNotEmpty() } ?: listOf(MultiReplace.Category("افتراضي"))

    fun save(ctx: Context, cats: List<MultiReplace.Category>) {
        runCatching { File(ctx.filesDir, FILE).writeText(MultiReplace.toJson(cats)) }
    }
}

/** Subtitle Edit's kinds of rule and search, in its words. */
internal val MultiReplace.Type.title: String
    get() = when (this) {
        MultiReplace.Type.CaseInsensitive -> "عادي"
        MultiReplace.Type.CaseSensitive -> "حساس لحالة الأحرف"
        MultiReplace.Type.RegularExpression -> "تعبير نمطي"
    }

// ============================================================================ multiple replace

/**
 * 3.0.28: Subtitle Edit's «Multiple replace» page: the categories of rules on one side, what they do
 * to the subtitle on the other (a line each, before and after, ticked to apply), recomputed as the
 * rules change. «Apply» changes the ticked lines as one undo step and stays, as Subtitle Edit's does.
 */
@Composable
fun MultipleReplacePage(vm: MainViewModel, handleBack: Boolean = true, onClose: () -> Unit) {
    val ed = vm.editor
    val ctx = LocalContext.current
    val chrome = LocalChrome.current
    val scope = rememberCoroutineScope()
    val cats = remember { ReplaceRules.load(ctx).toMutableStateList() }
    var preview by remember { mutableStateOf<MultiReplace.Preview?>(null) }
    // a line unticked stays unticked while the same fix comes back (SE: the unticked set)
    val unticked = remember { mutableStateMapOf<Triple<Int, String, String>, Boolean>() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var editing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }

    if (handleBack) TabBackHandler(onBack = onClose)

    // the rules saved as they change; the preview made again (off the main thread, as SE's timer does)
    LaunchedEffect(cats.toList()) {
        delay(300)
        val snapshot = cats.toList()
        withContext(Dispatchers.IO) { ReplaceRules.save(ctx, snapshot) }
    }
    LaunchedEffect(cats.toList(), ed.cues.toList()) {
        delay(150)
        val texts = ed.texts()
        val rules = cats.toList()
        preview = withContext(Dispatchers.Default) { MultiReplace.preview(texts, rules) }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val got = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.toString(Charsets.UTF_8)
                    MultiReplace.import(com.abdulrahman.hardsubocr.data.Saf.displayName(ctx, uri), text)
                }
            }
            val list = got.getOrNull()
            vm.message = when {
                got.isFailure -> "تعذر استيراد القواعد: ${got.exceptionOrNull()?.message}"
                list.isNullOrEmpty() -> "لا توجد قواعد استبدال في الملف"
                else -> { cats.addAll(list); "استُوردت " + Words.count(list.size, "مجموعة واحدة", "مجموعتان", "مجموعات", "مجموعة", "مجموعة") }
            }
        }
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) writeText(ctx, uri, MultiReplace.toJson(cats.toList()), bom = false) { vm.message = it }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        // UTF-8 with BOM so Excel reads non-Latin rules (as Subtitle Edit writes it)
        if (uri != null) writeText(ctx, uri, MultiReplace.toCsv(cats.toList()), bom = true) { vm.message = it }
    }

    val fixes = preview?.fixes.orEmpty()
    val ticked = fixes.filter { unticked[Triple(it.index, it.before, it.after)] != true }

    val header: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Column(Modifier.weight(1f)) {
                Text(swashTitle("استبدال متعدد"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Hint("سيتغير ${Words.lines(fixes.size)} من ${Words.num(ed.cues.size)}", maxLines = 1)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "المزيد") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Label("استيراد قواعد…") }, onClick = { menu = false; importer.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Label("تصدير قالب قواعد (.template)") }, onClick = { menu = false; exportJson.launch("Replace_Rules.template") })
                    DropdownMenuItem(text = { Label("تصدير CSV") }, onClick = { menu = false; exportCsv.launch("SE_Replace_Rules.csv") })
                }
            }
        }
    }

    val rulesList: @Composable (Modifier, HeadRoom) -> Unit = { mod, room ->
        val list = rememberLazyListState()
        LazyColumn(mod.underHead(room) { list.gone() }, list, contentPadding = remember(room, chrome) { room.over(start = 16.dp, end = 16.dp, top = 4.dp, bottom = chrome.bottom + 8.dp) }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "how") {
                // the patterns isolated left to right (U+2066 … U+2069), so "$1" does not read "1$"
                Hint("تمرّ كل الأسطر على كل قاعدة مفعّلة بالترتيب، وتعمل كل قاعدة على ما تركته التي قبلها. مثال: «تعبير نمطي» يبحث عن \u2066 +([.؟!،])\u2069 ويستبدل بـ \u2066$1\u2069 يزيل المسافة قبل علامة الترقيم.")
            }
            cats.forEachIndexed { ci, cat ->
                item(key = "cat$ci") {
                    CategoryCard(
                        cat, ci, preview?.errors.orEmpty(),
                        onActive = { cats[ci] = cat.copy(active = it) },
                        onRule = { ri -> editing = ci to ri },
                        onRuleActive = { ri, on -> cats[ci] = cat.copy(rules = cat.rules.mapIndexed { k, r -> if (k == ri) r.copy(active = on) else r }) },
                        onAdd = { editing = ci to -1 },
                        onRename = { renaming = ci },
                        onDelete = { cats.removeAt(ci); if (cats.isEmpty()) cats.add(MultiReplace.Category("افتراضي")) }
                    )
                }
            }
            item(key = "newCat") {
                LiquidButton(
                    onClick = { cats.add(MultiReplace.Category("مجموعة ${cats.size + 1}")); renaming = cats.size - 1 },
                    material = GlassMaterial.Clear,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Add, null); Label("مجموعة جديدة")
                }
            }
        }
    }

    val previewList: @Composable (Modifier, HeadRoom) -> Unit = { mod, under -> Headed(
        mod, under,
        head = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${ticked.size} من ${fixes.size} محدد", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { unticked.clear() }, enabled = fixes.isNotEmpty()) { Label("الكل") }
                TextButton(onClick = { fixes.forEach { unticked[Triple(it.index, it.before, it.after)] = true } }, enabled = fixes.isNotEmpty()) { Label("لا شيء") }
            }
        }
    ) { room ->
        Column(Modifier.fillMaxSize()) {
            val list = rememberLazyListState()
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().underHead(room) { list.gone() }.softEnds(16.dp, { 0f }, { list.left() / 40f }), list,
                contentPadding = remember(room) { room.over(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp) },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (fixes.isEmpty()) item(key = "none") { CenterNote(if (preview == null) "…" else "لا تغيّر القواعد المفعّلة أي سطر.") }
                items(fixes, key = { "${it.index}" }) { f ->
                    val key = Triple(f.index, f.before, f.after)
                    FixRow(f, unticked[key] != true) { on -> if (on) unticked.remove(key) else unticked[key] = true }
                }
            }
            LiquidButton(
                onClick = {
                    val n = ed.applyFixes(ticked)
                    vm.message = "استُبدل في ${Words.ofLines(n)}"
                },
                enabled = ticked.isNotEmpty(),
                material = GlassMaterial.Tinted,
                minHeight = 50.dp,
                shapeRadius = 16.dp,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = chrome.bottom + 8.dp)
            ) { Label("تطبيق على ${Words.ofLines(ticked.size)}", fontWeight = FontWeight.Bold) }
        }
    } }

    Box(Modifier.fillMaxSize().padding(start = chrome.start).imePadding()) {
        if (chrome.twoPane) {
            Headed(Modifier.fillMaxSize(), head = header) { room ->
                Row(Modifier.fillMaxSize()) {
                    rulesList(Modifier.weight(1f).fillMaxHeight(), room)
                    previewList(Modifier.weight(1f).fillMaxHeight(), room)
                }
            }
        } else {
            Headed(
                Modifier.fillMaxSize().widthIn(max = COLUMN_MAX).align(Alignment.TopCenter),
                head = {
                    Column(Modifier.fillMaxWidth()) {
                        header()
                        Segmented(listOf(0 to "القواعد", 1 to "المعاينة ${fixes.size}"), tab, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) { tab = it }
                    }
                }
            ) { room -> if (tab == 0) rulesList(Modifier.fillMaxSize(), room) else previewList(Modifier.fillMaxSize(), room) }
        }
    }

    val edit = editing
    val editCat = edit?.let { cats.getOrNull(it.first) }
    if (edit != null && editCat != null) {
        val (ci, ri) = edit
        val cat = editCat
        RuleDialog(
            rule = cat.rules.getOrNull(ri),
            onDismiss = { editing = null },
            onSave = { r ->
                cats[ci] = cat.copy(rules = if (ri < 0) cat.rules + r else cat.rules.mapIndexed { k, old -> if (k == ri) r else old })
                editing = null
            },
            onDelete = if (ri >= 0) ({ cats[ci] = cat.copy(rules = cat.rules.filterIndexed { k, _ -> k != ri }); editing = null }) else null
        )
    }
    val renameAt = renaming
    val renameCat = renameAt?.let { cats.getOrNull(it) }
    if (renameAt != null && renameCat != null) {
        val ci = renameAt
        val cat = renameCat
        var name by remember(ci) { mutableStateOf(cat.name) }
        LiquidDialog(
            onDismissRequest = { renaming = null },
            title = swashTitle("اسم المجموعة"),
            actions = listOf(
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { renaming = null },
                LiquidDialogAction("حفظ", DialogActionStyle.Solid) {
                    cats[ci] = cat.copy(name = name.trim().ifEmpty { cat.name })
                    renaming = null
                }
            )
        ) {
            OutlinedTextField(name, { name = it }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun writeText(ctx: Context, uri: Uri, text: String, bom: Boolean, onMessage: (String) -> Unit) {
    val ok = runCatching {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            if (bom) out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write(text.toByteArray(Charsets.UTF_8))
        }
    }.isSuccess
    onMessage(if (ok) "حُفظت القواعد" else "تعذر حفظ الملف")
}

private fun rulesOf(n: Int) = if (n == 0) "بلا قواعد" else Words.count(n, "قاعدة واحدة", "قاعدتان", "قواعد", "قاعدة", "قاعدة")

@Composable
private fun CategoryCard(
    cat: MultiReplace.Category,
    ci: Int,
    errors: Map<Pair<Int, Int>, String>,
    onActive: (Boolean) -> Unit,
    onRule: (Int) -> Unit,
    onRuleActive: (Int, Boolean) -> Unit,
    onAdd: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glassCard(RoundedCornerShape(22.dp)).padding(bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LiquidSwitch(cat.active, onActive)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(cat.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Hint(rulesOf(cat.rules.size) + if (cat.active) "" else " • متوقفة", maxLines = 1)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "المجموعة") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Label("إعادة التسمية") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Label("حذف المجموعة", color = scheme.error) }, onClick = { menu = false; confirm = true })
                }
            }
        }
        cat.rules.forEachIndexed { ri, r ->
            val err = errors[ci to ri]
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onRule(ri) }
                    .padding(start = 12.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidCheckbox(r.active, { onRuleActive(ri, it) })
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // a pattern reads left to right (LRI), plain text by its first letter (FSI)
                    val iso = if (r.type == MultiReplace.Type.RegularExpression) "\u2066" else "\u2068"
                    Text(
                        "«$iso${r.find}\u2069» ← «$iso${r.replaceWith}\u2069»",
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (r.active && cat.active) scheme.onSurface else scheme.onSurfaceVariant
                    )
                    val tags = listOfNotNull(r.type.title, if (r.isWholeWordActive) "كلمة كاملة" else null, r.description.ifBlank { null })
                    Hint(tags.joinToString(" • "), maxLines = 1)
                    if (err != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = scheme.error)
                        Spacer(Modifier.width(4.dp))
                        Text(err, color = scheme.error, fontSize = 12.sp, maxLines = 2)
                    }
                }
            }
        }
        TextButton(onClick = onAdd, modifier = Modifier.padding(start = 8.dp)) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Label("قاعدة")
        }
    }
    if (confirm) LiquidDialog(
        onDismissRequest = { confirm = false },
        title = swashTitle("حذف «${cat.name}»؟"),
        description = if (cat.rules.isEmpty()) "المجموعة بلا قواعد." else "تُحذف المجموعة وما فيها: ${rulesOf(cat.rules.size)}.",
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirm = false },
            LiquidDialogAction("حذف", DialogActionStyle.Destructive) { confirm = false; onDelete() }
        )
    )
}

@Composable
private fun FixRow(f: MultiReplace.Fix, on: Boolean, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(16.dp), refract = false)
            .clickable { onChange(!on) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.padding(top = 2.dp)) { LiquidCheckbox(on, onChange) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${f.index + 1}", color = scheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(f.before, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), color = scheme.onSurfaceVariant)
            Text(f.after, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), fontWeight = FontWeight.SemiBold)
            Hint(f.hits.joinToString(" + "), maxLines = 1)
        }
    }
}

/** One rule: what to find, what to put, its kind, «whole word» (plain kinds only), on or off. */
@Composable
private fun RuleDialog(rule: MultiReplace.Rule?, onDismiss: () -> Unit, onSave: (MultiReplace.Rule) -> Unit, onDelete: (() -> Unit)?) {
    var find by remember { mutableStateOf(rule?.find ?: "") }
    var replace by remember { mutableStateOf(rule?.replaceWith ?: "") }
    var description by remember { mutableStateOf(rule?.description ?: "") }
    var type by remember { mutableStateOf(rule?.type ?: MultiReplace.Type.CaseInsensitive) }
    var whole by remember { mutableStateOf(rule?.wholeWord ?: false) }
    var active by remember { mutableStateOf(rule?.active ?: true) }
    val error = remember(find, type) {
        if (type != MultiReplace.Type.RegularExpression || find.isEmpty()) null
        else runCatching { NetRegex(SeRegex.fixNewLine(find), multiline = true) }.exceptionOrNull()?.message?.lineSequence()?.firstOrNull()
    }
    val actions = buildList {
        if (onDelete != null) add(LiquidDialogAction("حذف", DialogActionStyle.Destructive, onClick = onDelete))
        add(LiquidDialogAction("إلغاء", DialogActionStyle.Quiet, onClick = onDismiss))
        add(LiquidDialogAction("حفظ", DialogActionStyle.Solid, enabled = find.isNotEmpty() && error == null) {
            onSave(MultiReplace.Rule(find, replace, description, active, type, whole))
        })
    }
    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle(if (rule == null) "قاعدة جديدة" else "القاعدة"),
        actions = actions
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(find, { find = it }, label = { Text("بحث عن") }, isError = error != null, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            if (error != null) Text("تعبير نمطي غير صالح: $error", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            OutlinedTextField(replace, { replace = it }, label = { Text("استبدال بـ") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it }, label = { Text("وصف") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            Segmented(MultiReplace.Type.entries.map { it to it.title }, type, modifier = Modifier.fillMaxWidth()) { type = it }
            if (type == MultiReplace.Type.RegularExpression) Hint("صيغة التعابير النمطية: \u2066$1\u2069 و\u2066${'$'}{name}\u2069 للمجموعات، و\u2066\\n\u2069 لفاصل السطر، و\u2066\\u \\l \\U \\L \\E\u2069 لحالة الأحرف.")
            SwitchRow("كلمة كاملة", if (type == MultiReplace.Type.RegularExpression) "للتعبير النمطي ‎\\b‎ خاص به" else null, whole, enabled = type != MultiReplace.Type.RegularExpression) { whole = it }
            SwitchRow("مفعّلة", null, active) { active = it }
        }
    }
}

// ============================================================================ find and replace

/**
 * 3.0.28: Subtitle Edit's find and replace (its Replace window, with Find's «Find previous»), under the
 * editor's bar. 3.0.36: laid out as Subtitle Edit lays it out — what to find (with its last 10
 * searches and «whole word»), what to replace it with, how to match (case sensitive, case insensitive,
 * regular expression); then «Find next» / «Find previous», «Replace & find next», «Replace all» and
 * «Count», each answered in the result line. Its settings are kept, as Subtitle Edit keeps them.
 * «Replace all» goes from the line open to the end, then asks before going on from the top (both one
 * undo step); past the last match a search asks before starting again from the top.
 */
@Composable
fun FindReplacePanel(vm: MainViewModel, maxHeight: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified) {
    val ed = vm.editor
    val s = vm.s
    val scheme = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf(s.findMode) }
    var whole by remember { mutableStateOf(s.findWholeWord) }
    var history by remember { mutableStateOf(s.findHistory) }
    var historyMenu by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<String, Boolean>?>(null) }  // text, found something
    var replaced by remember { mutableStateOf(0) }
    var wrap by remember { mutableStateOf<String?>(null) }
    var wrapAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var wrapNo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val finder = remember(mode, whole) { FindReplace(mode, whole) }
    val badRegex = remember(search, mode) {
        mode == FindReplace.Mode.RegularExpression && search.isNotEmpty() &&
            runCatching { com.abdulrahman.hardsubocr.core.NetRegex(com.abdulrahman.hardsubocr.core.SeRegex.fixNewLine(search)) }.isFailure
    }

    fun keep(text: String) {
        if (text.isEmpty()) return
        // FindService.AddToSearchHistory: most recent first, no repeats, ten at most
        val h = (listOf(text) + history.filter { it != text }).take(10)
        history = h; s.findHistory = h
    }

    fun show(f: FindReplace.Found?) {
        ed.findHit = f
        if (f != null) ed.selected = f.line
    }

    fun notFound() { result = "لم يُعثر على «$search»" to false; show(null) }

    fun next(fromTop: Boolean = false) {
        keep(search)
        val hit = ed.findHit
        val line = if (fromTop) 0 else hit?.line ?: (ed.selected ?: 0)
        val index = if (fromTop) 0 else hit?.let { it.index + it.text.length } ?: 0
        val f = finder.findNext(search, ed.texts(), line, index)
        if (f != null) { show(f); result = null; return }
        if (line == 0 && index == 0) { notFound(); return }
        wrap = "لم يُعثر على «$search» حتى آخر سطر. هل تبحث من البداية مرة أخرى؟"
        wrapAction = { next(fromTop = true) }
        wrapNo = { notFound() }
    }

    fun previous() {
        keep(search)
        val hit = ed.findHit
        val line = hit?.line ?: (ed.selected ?: (ed.cues.size - 1))
        val index = hit?.let { it.index - 1 } ?: (ed.cues.getOrNull(line)?.e?.text?.length ?: 0) - 1
        val f = finder.findPrevious(search, ed.texts(), line, index)
        if (f != null) { show(f); result = null } else result = "لم يُعثر على «$search» قبل هذا" to false
    }

    fun replaceOne() {
        keep(search)
        val hit = ed.findHit
        if (hit != null) {
            val texts = ed.texts()
            val done = texts.getOrNull(hit.line)?.let { finder.replaceOne(it, hit, search, replace) }
            if (done != null) {
                ed.setTexts(texts.mapIndexed { k, t -> if (k == hit.line) done.first else t })
                replaced++
                result = (if (replaced == 1) "استُبدل تطابق واحد" else "استُبدل $replaced") to true
                val f = finder.findNext(search, ed.texts(), hit.line, done.second)
                if (f != null) { show(f); return }
                show(null)
                return
            }
        }
        next()
    }

    fun replaceAll() {
        keep(search)
        val start = ed.findHit?.line ?: (ed.selected ?: 0)
        val lines = ed.texts().toMutableList()
        val n = finder.replaceAll(search, replace, lines, start)
        ed.setTexts(lines)
        show(null)
        fun report(total: Int) {
            result = (if (total == 0) "لم يُعثر على «$search»" else "استُبدل $total") to (total > 0)
            vm.message = "«$search» ← «$replace»: $total"
        }
        if (start > 0) {
            wrap = (if (n > 0) "استُبدل $n حتى آخر سطر. " else "لم يُعثر على «$search» حتى آخر سطر. ") + "هل تتابع من البداية؟"
            wrapAction = {
                val again = ed.texts().toMutableList()
                val m = finder.replaceAll(search, replace, again, 0, start)
                ed.setTexts(again, joinLast = n > 0)
                report(n + m)
            }
            wrapNo = { report(n) }
        } else report(n)
    }

    // Subtitle Edit's «Count», shown as one types (3.0.35 did): how many, and which one the line opened is
    val texts = remember(ed.cues.toList()) { ed.texts() }
    val total = remember(search, mode, whole, texts, badRegex) { if (search.isEmpty() || badRegex) 0 else finder.count(search, texts) }
    val ordinal = remember(ed.findHit, search, mode, whole, texts) {
        val hit = ed.findHit
        if (hit == null || search.isEmpty() || badRegex) 0 else {
            var k = 0
            var f = finder.findNext(search, texts, 0, 0)
            var guard = 0
            while (f != null && guard++ < 200_000) {
                k++
                if (f.line == hit.line && f.index == hit.index) break
                if (f.line > hit.line || f.line == hit.line && f.index > hit.index) { k = 0; break }
                f = finder.findNext(search, texts, f.line, f.index + maxOf(1, f.text.length))
            }
            if (f == null) 0 else k
        }
    }

    // 3.0.37: a find bar — three short rows: find (its count in it) with up / down; replace with its two
    // actions; Subtitle Edit's options as chips, a line under them saying what the one set does
    val ok = search.isNotEmpty() && !badRegex
    val count = when {
        search.isEmpty() -> null
        badRegex -> "خطأ"
        total == 0 -> "لا نتائج"
        ordinal > 0 -> "$ordinal من $total"
        else -> Words.count(total, "نتيجة واحدة", "نتيجتان", "نتائج", "نتيجة", "نتيجة")
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainerHigh.copy(alpha = if (isDarkScheme()) 0.6f else 0.8f))
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ---- find
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                FindField(
                    search, { search = it; ed.findHit = null; result = null; replaced = 0 }, "بحث عن",
                    error = badRegex,
                    leading = {
                        if (history.isNotEmpty()) IconButton(onClick = { historyMenu = true }, modifier = Modifier.size(36.dp)) {
                            Icon(AppIcons.History, "عمليات البحث الأخيرة", Modifier.size(20.dp))
                        } else Icon(Icons.Filled.Search, null, Modifier.padding(horizontal = 8.dp).size(20.dp), tint = scheme.onSurfaceVariant)
                    },
                    trailing = if (count == null) null else ({
                        Text(
                            count, fontSize = 12.sp, maxLines = 1, fontWeight = if (ordinal > 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = when { badRegex || total == 0 -> scheme.error; ordinal > 0 -> scheme.primary; else -> scheme.onSurfaceVariant },
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    })
                )
                DropdownMenu(historyMenu, onDismissRequest = { historyMenu = false }) {
                    history.forEach { h ->
                        DropdownMenuItem(
                            text = { Label(h) },
                            onClick = { historyMenu = false; search = h; ed.findHit = null; result = null },
                            trailingIcon = {
                                IconButton(onClick = { val l = history - h; history = l; s.findHistory = l; if (l.isEmpty()) historyMenu = false }) {
                                    Icon(Icons.Filled.Close, "إزالة", Modifier.size(18.dp))
                                }
                            }
                        )
                    }
                    DropdownMenuItem(text = { Label("مسح السجل", color = scheme.error) }, onClick = { historyMenu = false; history = emptyList(); s.findHistory = emptyList() })
                }
            }
            Spacer(Modifier.width(6.dp))
            // the lines run down the list: up is the one before, down the one after
            FilledTonalIconButton(onClick = { previous() }, enabled = ok && total > 0, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Filled.KeyboardArrowUp, "السابق")
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalIconButton(onClick = { next() }, enabled = ok && total > 0, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, "التالي")
            }
        }
        // ---- replace
        Row(verticalAlignment = Alignment.CenterVertically) {
            FindField(replace, { replace = it }, "استبدال بـ", modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            LiquidButton(
                onClick = { replaceOne() }, enabled = ok && total > 0, material = GlassMaterial.Tinted,
                minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) { Label("استبدال", fontSize = 13.sp) }
            Spacer(Modifier.width(4.dp))
            LiquidButton(
                onClick = { replaceAll() }, enabled = ok && total > 0, material = GlassMaterial.Clear,
                minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) { Label("الكل", fontSize = 13.sp) }
        }
        // ---- Subtitle Edit's options
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OptionChip("Aa", "حالة الأحرف", mode == FindReplace.Mode.CaseSensitive) {
                mode = if (mode == FindReplace.Mode.CaseSensitive) FindReplace.Mode.CaseInsensitive else FindReplace.Mode.CaseSensitive
                s.findMode = mode; ed.findHit = null; result = null
            }
            OptionChip("ab", "كلمة كاملة", whole && mode != FindReplace.Mode.RegularExpression, enabled = mode != FindReplace.Mode.RegularExpression) {
                whole = !whole; s.findWholeWord = whole; ed.findHit = null; result = null
            }
            OptionChip(".*", "تعبير نمطي", mode == FindReplace.Mode.RegularExpression) {
                mode = if (mode == FindReplace.Mode.RegularExpression) FindReplace.Mode.CaseInsensitive else FindReplace.Mode.RegularExpression
                s.findMode = mode; ed.findHit = null; result = null
            }
        }
        val note = when {
            mode == FindReplace.Mode.RegularExpression -> mode.what
            mode == FindReplace.Mode.CaseSensitive -> mode.what
            whole -> "كلمة كاملة: لا يجد «حسن» داخل «حسناً»."
            else -> null
        }
        if (note != null) Hint(note)
        androidx.compose.animation.AnimatedVisibility(result != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            val r = result
            if (r != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (r.second) AppIcons.Done else Icons.Filled.Info, null, Modifier.size(16.dp), tint = if (r.second) Good.ink else scheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(r.first, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }

    wrap?.let { msg ->
        LiquidDialog(
            onDismissRequest = { val n = wrapNo; wrap = null; wrapAction = null; wrapNo = null; n?.invoke() },
            title = swashTitle("المتابعة من البداية"),
            description = msg,
            actions = listOf(
                LiquidDialogAction("لا", DialogActionStyle.Quiet) { val n = wrapNo; wrap = null; wrapAction = null; wrapNo = null; n?.invoke() },
                LiquidDialogAction("نعم", DialogActionStyle.Solid) { val a = wrapAction; wrap = null; wrapAction = null; wrapNo = null; a?.invoke() }
            )
        )
    }
}

/** A short text field of the find bar: [leading] and [trailing] inside it, the hint while it is empty. */
@Composable
private fun FindField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    androidx.compose.foundation.text.BasicTextField(
        value, onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surface.copy(alpha = 0.7f))
                    .border(
                        if (focused || error) 1.5.dp else 1.dp,
                        when { error -> scheme.error; focused -> scheme.primary; else -> scheme.outlineVariant },
                        RoundedCornerShape(14.dp)
                    )
                    .padding(start = if (leading == null) 12.dp else 2.dp, end = if (trailing == null) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leading?.invoke()
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1)
                    inner()
                }
                trailing?.invoke()
            }
        }
    )
}

/** One of Subtitle Edit's find options as a chip: its sign and its name, lit while it is set. */
@Composable
private fun OptionChip(sign: String, label: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) scheme.primary else scheme.surface.copy(alpha = 0.6f))
            .border(1.dp, if (on) scheme.primary else scheme.outlineVariant, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            sign, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) scheme.onPrimary else scheme.primary,
            style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
        )
        Spacer(Modifier.width(6.dp))
        Label(label, fontSize = 13.sp, color = if (on) scheme.onPrimary else scheme.onSurface)
    }
}

/** Subtitle Edit's find modes: Case insensitive (here «عادي»), Case sensitive, Regular expression. */
internal val FindReplace.Mode.title: String
    get() = when (this) {
        FindReplace.Mode.CaseInsensitive -> "عادي"
        FindReplace.Mode.CaseSensitive -> "حالة الأحرف"
        FindReplace.Mode.RegularExpression -> "تعبير نمطي"
    }

/** What a find mode does, in a line under the choice. */
internal val FindReplace.Mode.what: String
    get() = when (this) {
        FindReplace.Mode.CaseInsensitive -> "يجد ما كتبته كما هو، ولا يفرّق بين الحروف اللاتينية الكبيرة والصغيرة (A = a)."
        FindReplace.Mode.CaseSensitive -> "يفرّق بين الحروف اللاتينية الكبيرة والصغيرة (A ≠ a). لا أثر له في العربية."
        FindReplace.Mode.RegularExpression -> "نمط بحث بالتعابير النمطية (Regex)، مثل \u2066\\d+\u2069 للأرقام، و\u2066$1\u2069 لإعادة استخدام المجموعة في الاستبدال."
    }

/** The match found, lit in its line's text (no focus needed). */
internal fun findHighlight(hit: FindReplace.Found?, line: Int, text: String, color: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.input.VisualTransformation {
    if (hit == null || hit.line != line || hit.index + hit.text.length > text.length || text.substring(hit.index, hit.index + hit.text.length) != hit.text) {
        return androidx.compose.ui.text.input.VisualTransformation.None
    }
    return androidx.compose.ui.text.input.VisualTransformation { s ->
        val b = androidx.compose.ui.text.AnnotatedString.Builder(s)
        if (hit.index + hit.text.length <= s.length) {
            b.addStyle(androidx.compose.ui.text.SpanStyle(background = color), hit.index, hit.index + hit.text.length)
        }
        androidx.compose.ui.text.input.TransformedText(b.toAnnotatedString(), androidx.compose.ui.text.input.OffsetMapping.Identity)
    }
}

