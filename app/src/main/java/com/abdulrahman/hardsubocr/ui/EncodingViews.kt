package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.TextEnc
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 3.0.36: Subtitle Edit's encodings of the open file, on one page of the editor (⋮ ← «الترميز»):
 *
 * - «الحفظ بـ»: Subtitle Edit's «Encoding» on the toolbar — what the file is written in when saved: UTF-8
 *   with or without its BOM, the code page it was read in, or any other ([EncodingList]); a code page
 *   that cannot hold some letters of the subtitle says how many (they are written «?»).
 * - «قراءة بترميز مختار يدويًا»: «Import subtitle with manually chosen encoding» for the open file — the
 *   encodings with their code page, a search over them, the file previewed in the one picked, then read
 *   again in it.
 *
 * Opening a file finds its encoding as Subtitle Edit does ([com.abdulrahman.hardsubocr.core.SeEncoding]),
 * and with «تحويل الترميز تلقائيًا إلى UTF-8 عند الفتح» (the settings) it is saved as UTF-8.
 */
@Composable
fun EncodingPage(vm: MainViewModel, handleBack: Boolean = true, onClose: () -> Unit) {
    val ed = vm.editor
    val chrome = LocalChrome.current
    val scheme = MaterialTheme.colorScheme
    if (handleBack) TabBackHandler(onBack = onClose)
    val read = ed.readEnc
    var otherSave by remember { mutableStateOf(false) }
    // the encoding picked to read the file in (not yet read), and the file previewed in it
    var pick by remember { mutableStateOf(read ?: TextEnc.Utf8WithoutBom) }
    var preview by remember { mutableStateOf("") }
    var confirmReread by remember { mutableStateOf(false) }
    LaunchedEffect(pick, ed.canReread) {
        preview = if (ed.canReread) withContext(Dispatchers.Default) { ed.previewIn(pick) } else ""
    }
    val missing = remember(ed.saveEnc, ed.cues.toList(), ed.format) { ed.unmappable() }

    Headed(
        Modifier.fillMaxSize().padding(start = chrome.start),
        head = {
            Row(
                Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                Column(Modifier.weight(1f)) {
                    Text(swashTitle("الترميز"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Hint("${Words.file(ed.name + ed.format.ext)} • يُحفظ ${ed.saveEnc.title}", maxLines = 1)
                }
            }
        }
    ) { room ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val list = rememberLazyListState()
            LazyColumn(
                Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().underHead(room) { list.gone() }, list,
                contentPadding = remember(room, chrome) { room.over(top = 4.dp, bottom = chrome.bottom) }
            ) {
                item(key = "read") {
                    SectionCard("قُرئ الملف بـ", "📖", cardPad) {
                        Text(read?.title ?: "لم يُقرأ من ملف", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Hint(if (read == null) "ترجمة جديدة: تُحفظ UTF-8." else ed.readHow.title + if (read.isUtf8) "" else " — ⁦${read.javaName}⁩")
                    }
                }
                item(key = "save") {
                    SectionCard("ترميز الحفظ", "💾", cardPad, subtitle = "الترميز الذي يُكتب به الملف عند الحفظ") {
                        val options = buildList {
                            add(ChoiceItem(TextEnc.Utf8WithBom, TextEnc.Utf8WithBom.title, "الموصى به: يدعمه أندرويد وويندوز والمشغّلات الحديثة"))
                            add(ChoiceItem(TextEnc.Utf8WithoutBom, TextEnc.Utf8WithoutBom.title, "بدون علامة BOM في بداية الملف، للأدوات والمواقع التي لا تدعمها"))
                            if (read != null && !read.isUtf8) add(ChoiceItem(read, read.title, "ترميز الملف الأصلي، لبرامج قديمة لا تقرأ UTF-8"))
                            val s = ed.saveEnc
                            if (!s.isUtf8 && s != read) add(ChoiceItem(s, s.title, "⁦${s.javaName}⁩"))
                        }
                        ChoiceList(options, ed.saveEnc) { ed.saveIn(it); vm.message = "يُحفظ ${it.title} عند الحفظ" }
                        if (missing > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "حروف لا يدعمها هذا الترميز: $missing، وستُحفظ «?». يدعم UTF-8 كل الحروف.",
                                color = scheme.error, fontSize = 13.sp, lineHeight = 18.sp
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = { otherSave = !otherSave }) { Label(if (otherSave) "إخفاء الترميزات" else "ترميز آخر…") }
                        if (otherSave) {
                            EncodingList(ed.saveEnc, includeUtf8 = false) { ed.saveIn(it); vm.message = "يُحفظ ${it.title} عند الحفظ" }
                        }
                        Hint("يُطبَّق عند الحفظ التالي. وفي الإعدادات ← «ملف الترجمة»: «تحويل الترميز تلقائيًا إلى UTF-8 عند الفتح».")
                    }
                }
                item(key = "manual") {
                    SectionCard("إعادة فتح الملف بترميز آخر", "🔤", cardPad, subtitle = "إذا ظهرت حروف الملف غير مفهومة") {
                        if (!ed.canReread) {
                            Hint("للملفات المفتوحة من الجهاز: هذه الترجمة لم تُقرأ من ملف (أو كتبها التطبيق UTF-8).")
                        } else {
                            Hint("اختر الترميز الذي تظهر به المعاينة صحيحة، ثم اقرأ الملف به.")
                            Spacer(Modifier.height(8.dp))
                            EncodingList(pick, includeUtf8 = true) { pick = it }
                            Spacer(Modifier.height(10.dp))
                            Text("معاينة • ${pick.title}", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.7f))
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                // each line in its own direction, across the box: the times from the left, Arabic from the right
                                Text(
                                    preview,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.ContentOrLtr),
                                    fontSize = 13.sp, lineHeight = 19.sp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            LiquidButton(
                                onClick = { if (ed.dirty) confirmReread = true else reread(vm, pick) },
                                material = GlassMaterial.Tinted,
                                modifier = Modifier.fillMaxWidth()
                            ) { Label("إعادة فتح الملف بهذا الترميز") }
                        }
                    }
                }
            }
        }
    }

    if (confirmReread) {
        LiquidDialog(
            onDismissRequest = { confirmReread = false },
            title = swashTitle("إعادة فتح الملف؟"),
            description = "يُعاد فتح «${ed.fileName}» بترميز «${pick.title}»، وتُفقد التعديلات التي أُجريت منذ فتحه.",
            actions = listOf(
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmReread = false },
                LiquidDialogAction("قراءة", DialogActionStyle.Destructive) { confirmReread = false; reread(vm, pick) }
            )
        )
    }
}

private fun reread(vm: MainViewModel, enc: TextEnc) {
    val ed = vm.editor
    if (ed.rereadIn(enc) { vm.message = it }) vm.message = "قُرئ الملف بترميز ${Words.ltr(enc.title)}: ${Words.lines(ed.cues.size)}"
}

/**
 * The encodings as ManualChosenEncoding lists them (EncodingHelper.GetEncodings: UTF-8, then the code
 * pages from 874 up), searched by name, code page or Java name; the one [selected] marked and shown
 * first in view.
 */
@Composable
internal fun EncodingList(selected: TextEnc, includeUtf8: Boolean, high: androidx.compose.ui.unit.Dp = 260.dp, onPick: (TextEnc) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val all = remember(includeUtf8) { TextEnc.all.filter { includeUtf8 || !it.isUtf8 } }
    val shown = remember(query, all) {
        val q = query.trim()
        if (q.isEmpty()) all
        else all.filter { e -> listOf(e.title, e.key, e.javaName, e.codePage.toString()).any { it.contains(q, ignoreCase = true) } }
    }
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        val i = all.indexOf(selected)
        if (i > 0) state.scrollToItem((i - 1).coerceAtLeast(0))
    }
    OutlinedTextField(
        query, { query = it },
        placeholder = { Text("البحث في الترميزات") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "مسح") } },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        textStyle = fieldStyle()
    )
    Spacer(Modifier.height(8.dp))
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .heightIn(max = high)
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.5f)),
        state = state,
        contentPadding = PaddingValues(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (shown.isEmpty()) item(key = "none") { Hint("لا ترميز بهذا الاسم", Modifier.padding(12.dp)) }
        items(shown, key = { it.key }) { e ->
            val on = e == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) scheme.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onPick(e) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    Text("⁦${e.javaName}⁩", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                }
                if (on) {
                    Spacer(Modifier.width(8.dp))
                    Icon(AppIcons.Done, null, Modifier.size(20.dp), tint = scheme.primary)
                }
            }
        }
    }
}
