package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import com.abdulrahman.hardsubocr.ui.theme.ink
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
        val texts = ed.words()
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
            OutlinedTextField(name, { name = it }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), textStyle = fieldStyle())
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
            OutlinedTextField(find, { find = it }, label = { Text("بحث عن") }, isError = error != null, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), textStyle = fieldStyle())
            if (error != null) Text("تعبير نمطي غير صالح: $error", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            OutlinedTextField(replace, { replace = it }, label = { Text("استبدال بـ") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), textStyle = fieldStyle())
            OutlinedTextField(description, { description = it }, label = { Text("وصف") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), textStyle = fieldStyle())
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
 *
 * 3.0.58: two rows of one height, a field and its two actions in each, in the two columns of the bar over them (one row where there
 * is the width for it). What was a row of its own, cut at its end, is behind the glass at the field's beginning: how to match,
 * each with its name whole and what it does, and the last searches; the signs of what is set stand in the field. What came of a
 * search or a replacement is said in its field.
 */
@Composable
fun FindReplacePanel(vm: MainViewModel) {
    val ed = vm.editor
    val s = vm.s
    val scheme = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf(s.findMode) }
    var whole by remember { mutableStateOf(s.findWholeWord) }
    var history by remember { mutableStateOf(s.findHistory) }
    val options = rememberPopupAnchor()
    var optionsOpen by remember { mutableStateOf(false) }
    /** The match shown is the first there is: said once «the one before» was asked for. */
    var atFirst by remember { mutableStateOf(false) }
    /** How many have been replaced; null: nothing asked for yet. */
    var replaced by remember { mutableStateOf<Int?>(null) }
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

    fun notFound() = show(null)

    fun next(fromTop: Boolean = false) {
        keep(search)
        atFirst = false
        val hit = ed.findHit
        val line = if (fromTop) 0 else hit?.line ?: (ed.selected ?: 0)
        val index = if (fromTop) 0 else hit?.let { it.index + it.text.length } ?: 0
        val f = finder.findNext(search, ed.words(), line, index)
        if (f != null) { show(f); return }
        if (line == 0 && index == 0) { notFound(); return }
        wrap = "لم يُعثر على «$search» حتى آخر سطر. هل تبحث من البداية مرة أخرى؟"
        wrapAction = { next(fromTop = true) }
        wrapNo = { notFound() }
    }

    fun previous() {
        keep(search)
        val hit = ed.findHit
        val line = hit?.line ?: (ed.selected ?: (ed.cues.size - 1))
        val index = hit?.let { it.index - 1 } ?: (ed.words().getOrNull(line)?.length ?: 0) - 1
        val f = finder.findPrevious(search, ed.words(), line, index)
        atFirst = f == null
        if (f != null) show(f)
    }

    fun replaceOne() {
        keep(search)
        val hit = ed.findHit
        if (hit != null) {
            val texts = ed.words()
            val done = texts.getOrNull(hit.line)?.let { finder.replaceOne(it, hit, search, replace) }
            if (done != null) {
                ed.setWords(texts.mapIndexed { k, t -> if (k == hit.line) done.first else t })
                replaced = (replaced ?: 0) + 1
                val f = finder.findNext(search, ed.words(), hit.line, done.second)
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
        val lines = ed.words().toMutableList()
        val n = finder.replaceAll(search, replace, lines, start)
        ed.setWords(lines)
        show(null)
        fun report(total: Int) {
            replaced = total
            vm.message = "«$search» ← «$replace»: $total"
        }
        if (start > 0) {
            wrap = (if (n > 0) "استُبدل $n حتى آخر سطر. " else "لم يُعثر على «$search» حتى آخر سطر. ") + "هل تتابع من البداية؟"
            wrapAction = {
                val again = ed.words().toMutableList()
                val m = finder.replaceAll(search, replace, again, 0, start)
                ed.setWords(again, joinLast = n > 0)
                report(n + m)
            }
            wrapNo = { report(n) }
        } else report(n)
    }

    // Subtitle Edit's «Count», shown as one types (3.0.35 did): how many, and which one the line opened is
    val texts = remember(ed.cues.toList()) { ed.words() }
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

    val ok = search.isNotEmpty() && !badRegex && total > 0
    val count = when {
        search.isEmpty() -> null
        badRegex -> "نمط غير صالح"
        total == 0 -> "لا نتائج"
        atFirst -> "أول نتيجة"
        ordinal > 0 -> "$ordinal من $total"
        else -> Words.count(total, "نتيجة واحدة", "نتيجتان", "نتائج", "نتيجة", "نتيجة")
    }
    fun matched(set: () -> Unit) { set(); s.findMode = mode; s.findWholeWord = whole; ed.findHit = null; atFirst = false; replaced = null }
    val regex = mode == FindReplace.Mode.RegularExpression
    val signs = listOfNotNull("Aa".takeIf { mode == FindReplace.Mode.CaseSensitive }, "ab".takeIf { whole && !regex }, ".*".takeIf { regex })

    val find: @Composable (Modifier) -> Unit = { mod ->
        FindField(
            search, { search = it; ed.findHit = null; atFirst = false; replaced = null }, "بحث عن", mod,
            error = badRegex, onGo = { if (ok) next() },
            leading = { FindOptionsButton(options, signs, onOpen = { optionsOpen = true }) },
            says = count, saysInk = when { badRegex || total == 0 -> scheme.error; ordinal > 0 -> scheme.primary; else -> scheme.onSurfaceVariant }
        )
    }
    val with: @Composable (Modifier) -> Unit = { mod ->
        FindField(
            replace, { replace = it }, "استبدال بـ", mod, onGo = null,
            leading = { Icon(AppIcons.FindReplace, null, Modifier.padding(start = 13.dp, end = 9.dp).size(20.dp), tint = scheme.onSurfaceVariant) },
            says = replaced?.let { if (it == 0) "لم يُستبدل شيء" else "استُبدل $it" }, saysInk = if (replaced == 0) scheme.onSurfaceVariant else Good.ink
        )
    }
    // the lines run down the list: up is the one before, down the one after
    val steps: @Composable (Modifier) -> Unit = { mod ->
        GlassPlate(mod, high = findHigh()) {
            PlateHalf("السابق", ok, Modifier.weight(1f), { previous() }) { Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(24.dp), tint = it) }
            PlateHalf("التالي", ok, Modifier.weight(1f), { next() }) { Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(24.dp), tint = it) }
        }
    }
    val actions: @Composable (Modifier) -> Unit = { mod ->
        val words = rememberLabels(remember { listOf("استبدال", "الكل") }, 13.5.sp, FontWeight.SemiBold)
        GlassPlate(mod, high = findHigh()) {
            PlateHalf("استبدال", ok, Modifier.weight(1.24f), { replaceOne() }) { Label("استبدال", Modifier.padding(horizontal = 4.dp), color = if (ok) scheme.primary else it, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, among = words) }
            Box(Modifier.width(1.dp).height(20.dp).background(scheme.onSurface.copy(alpha = 0.12f)))
            PlateHalf("استبدال الكل", ok, Modifier.weight(1f), { replaceAll() }) { Label("الكل", Modifier.padding(horizontal = 4.dp), color = it, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, among = words) }
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
        // both columns are the same in both rows, whatever is in them
        val side = if (maxWidth < 330.dp) 100.dp else 112.dp
        if (maxWidth >= 600.dp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            find(Modifier.weight(1f)); steps(Modifier.width(96.dp)); with(Modifier.weight(1f)); actions(Modifier.width(side))
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { find(Modifier.weight(1f)); steps(Modifier.width(side)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { with(Modifier.weight(1f)); actions(Modifier.width(side)) }
        }
    }
    GlassPopup(optionsOpen, options, onDismiss = { optionsOpen = false }, look = remember { PopupLook(title = "خيارات البحث") { room -> 322.dp.coerceAtMost(room.width) } }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelChoice("مطابقة حالة الأحرف", "A تختلف عن a، ولا أثر لها في العربية", mode == FindReplace.Mode.CaseSensitive, sign = "Aa") {
                matched { mode = if (mode == FindReplace.Mode.CaseSensitive) FindReplace.Mode.CaseInsensitive else FindReplace.Mode.CaseSensitive }
            }
            PanelChoice("كلمة كاملة", "لا يجد «حسن» داخل «حسنًا»", whole && !regex, enabled = !regex, sign = "ab") { matched { whole = !whole } }
            PanelChoice("تعبير نمطي", "مثل \u2066\\d+\u2069 للأرقام، و\u2066$1\u2069 للمجموعة في الاستبدال", regex, sign = ".*") {
                matched { mode = if (regex) FindReplace.Mode.CaseInsensitive else FindReplace.Mode.RegularExpression }
            }
            if (history.isNotEmpty()) Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("آخر عمليات البحث", Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
                    TextButton({ history = emptyList(); s.findHistory = emptyList() }, Modifier.height(36.dp)) { Label("مسح", fontSize = 13.sp) }
                }
                for (h in history) key(h) {
                    SearchedRow(h, onRemove = { (history - h).let { l -> history = l; s.findHistory = l } }) { optionsOpen = false; search = h; ed.findHit = null; atFirst = false; replaced = null }
                }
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

/** The height of all that is in the find bar; with the phone's largest text, that of its words. */
@Composable
private fun findHigh(): androidx.compose.ui.unit.Dp = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(44.dp, 27.sp.toDp()) }

/** A field of the find bar: [leading] in it, the hint while it is empty, and at its end what came of it ([says]). */
@Composable
private fun FindField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    onGo: (() -> Unit)?,
    leading: @Composable () -> Unit,
    says: String?,
    saysInk: androidx.compose.ui.graphics.Color
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val edge by androidx.compose.animation.animateColorAsState(when { error -> scheme.error; focused -> scheme.primary; else -> scheme.primary.copy(alpha = 0f) }, label = "findEdge")
    androidx.compose.foundation.text.BasicTextField(
        value, onChange,
        singleLine = true,
        textStyle = fieldStyle(MaterialTheme.typography.bodyLarge).copy(color = scheme.onSurface, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = if (onGo != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = if (onGo != null) androidx.compose.foundation.text.KeyboardActions(onSearch = { onGo() }) else androidx.compose.foundation.text.KeyboardActions.Default,
        modifier = modifier
            .height(findHigh())
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxSize()
                    .background(scheme.surfaceContainerHighest, shape)
                    .border(1.5.dp, edge, shape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leading()
                Box(Modifier.weight(1f).padding(end = if (says == null) 14.dp else 0.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Label(hint, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant.copy(alpha = 0.8f))
                    inner()
                }
                if (says != null) Text(says, Modifier.padding(start = 8.dp, end = 14.dp), fontSize = 12.sp, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold, color = saysInk)
            }
        }
    )
}

/** At the beginning of the search's field: how it matches, and the last searches. The signs of what is set beside it. */
@Composable
private fun FindOptionsButton(anchor: PopupAnchor, signs: List<String>, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Search)
    val more = androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.KeyboardArrowDown)
    // the glass that opens is drawn out of it, and what is on it goes with the first of the way
    val face = remember(icon, more) {
        PopupFace { _, a, _, t, ink, _ ->
            val gone = 1f - smoothstep(0.06f, 0.36f, t)
            if (gone > 0.004f) glyphs(icon, more, a, ink.copy(alpha = ink.alpha * gone))
        }
    }
    val spot = remember { arrayOfNulls<Rect>(1) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp, findHigh())
                .onGloballyPositioned { if (it.isAttached) spot[0] = it.boundsInRoot() }
                .clickable(interactionSource = src, indication = null, role = Role.Button) { anchor.at = spot[0]; anchor.face = face; onOpen() }
                .pressScale(src)
                .semantics { contentDescription = "خيارات البحث" }
                .drawBehind { if (!anchor.away) glyphs(icon, more, Rect(Offset.Zero, size), scheme.onSurface) }
        )
        for (sign in signs) Text(
            sign, Modifier.padding(end = 7.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = scheme.primary,
            style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
        )
    }
}

/** The glass of a search and the little arrow that says there is more under it, in [a]. */
private fun DrawScope.glyphs(icon: Painter, more: Painter, a: Rect, ink: androidx.compose.ui.graphics.Color) {
    val way = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) -1f else 1f
    val big = 21.dp.toPx(); val small = 14.dp.toPx()
    val tint = androidx.compose.ui.graphics.ColorFilter.tint(ink.copy(alpha = 1f))
    translate(a.center.x - way * 4.dp.toPx() - big / 2, a.center.y - big / 2) { with(icon) { draw(androidx.compose.ui.geometry.Size(big, big), ink.alpha, tint) } }
    translate(a.center.x + way * 13.dp.toPx() - small / 2, a.center.y - small / 2) { with(more) { draw(androidx.compose.ui.geometry.Size(small, small), ink.alpha * 0.7f, tint) } }
}

/** One of the last searches, as it was written. */
@Composable
private fun SearchedRow(text: String, onRemove: () -> Unit, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).panelPress(src, 15.dp).clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onPick).padding(start = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(AppIcons.History, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
        Spacer(Modifier.width(13.dp))
        Text(text, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = TextDirection.Content), textAlign = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) androidx.compose.ui.text.style.TextAlign.Right else androidx.compose.ui.text.style.TextAlign.Left)
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Close, "إزالة", Modifier.size(16.dp), tint = scheme.onSurfaceVariant) }
    }
}

/** One of the actions of a [GlassPlate], as high as it is: [content] in the ink it is to have. */
@Composable
private fun PlateHalf(name: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable (androidx.compose.ui.graphics.Color) -> Unit) {
    val ink = androidx.compose.material3.LocalContentColor.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Button) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); onClick() }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) { content(if (enabled) ink else ink.copy(alpha = 0.32f)) }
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

