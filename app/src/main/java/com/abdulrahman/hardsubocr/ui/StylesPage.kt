package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssHead
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssStylesFile
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.scaled
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.StyleShelf
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================ the styles of a file, and those kept (3.0.59)
//
// Aegisub's styles manager (src/dialog_style_manager.cpp): the styles of the script, and beside them a storage of styles kept from one
// file to the next, one of a catalog of storages; in both a style is made, edited, copied, deleted and put in another order, copied
// from the one to the other, and taken into the file from another script. Each is seen here as it is on the film.

/** A style, and where it is: in the storage ([kept]), or in the file. */
private data class Which(val name: String, val kept: Boolean)

/** What is asked before it is done. */
private sealed class Asked {
    class Name(val style: AssStyle, val kept: Boolean) : Asked()
    class Delete(val style: AssStyle, val kept: Boolean, val lines: Int) : Asked()
    /** One of its name is there already, where it is copied to: the storage ([kept]) or the file. */
    class Same(val style: AssStyle, val kept: Boolean) : Asked()
    /** Styles of the file or the storage [name], to be taken into the storage ([kept]) or the file. */
    class From(val name: String, val file: AssStylesFile, val kept: Boolean) : Asked()
    /** The storage as a file. */
    object Out : Asked()
    object Storage : Asked()
    object NoStorage : Asked()
}

/** What a button of the page opens: a style's own menu, the page's, the storages. */
@Stable
private class PageMenu {
    val anchor = PopupAnchor()
    var of by mutableStateOf<Which?>(null)
    var open by mutableStateOf(false)
    fun show(at: Rect?, what: Which?, face: PopupFace = DotsFace) { of = what; anchor.at = at; anchor.face = face; open = true }
}

/** A real line of the file in the style [name], to show it by: the nearest to where the film is; its words alone. None is in it: another of the file's. */
internal fun wordsOf(ed: SubtitleEditor, name: String?): String {
    val at = ed.playheadMs ?: ed.selected?.let { ed.cues.getOrNull(it)?.e?.startMs } ?: 0L
    fun near(all: List<Cue>) = all.filter { TagLine.plain(it.e.text).isNotBlank() }.minByOrNull { kotlin.math.abs(it.e.startMs - at) }
    val c = near(ed.cues.filter { ed.styleName(it.e) == name }) ?: near(ed.cues) ?: return "نص المعاينة"
    return TagLine.plain(c.e.text).trim()
}

@Composable
internal fun StylesPage(vm: MainViewModel, still: Bitmap?, onLines: () -> Unit, onAddFont: () -> Unit, onClose: () -> Unit) {
    val ed = vm.editor
    val head = ed.head ?: return
    val chrome = LocalChrome.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shelf = vm.styleShelf
    var tab by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<Which?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }
    val menu = remember { PageMenu() }
    val more = remember { PageMenu() }
    // (3.0.62: out of its row and back into it, as the fonts' list)
    val storages = remember { PageMenu().apply { anchor.row = ROW_CORNER } }
    val high = head.playRes.second
    val two = !chrome.short && (chrome.twoPane || chrome.wide)

    fun all(kept: Boolean) = if (kept) shelf.styles.map { StyleShelf.taken(it, high) } else ed.styles
    fun find(w: Which): AssStyle? = all(w.kept).lastOrNull { it.name == w.name }
    /** The styles of the one place or the other made [next]; [moved]: lines of the file that go from one style to another. */
    fun put(kept: Boolean, next: List<AssStyle>, moved: Map<String, String> = emptyMap(), key: Any? = null) { if (kept) shelf.put(next.map { StyleShelf.kept(it, high) }) else ed.restyle(next, moved, key) }
    fun free(kept: Boolean, name: String) = AssHead.free(name) { n -> all(kept).any { it.name == n } }
    // the one in the pane beside the list: the open line's, or the first
    val shown = editing?.takeIf { find(it) != null } ?: if (two) (vm.hands.first?.let(ed::styleName) ?: ed.styles.firstOrNull()?.name)?.let { Which(it, false) } else null

    fun fresh(kept: Boolean) {
        // (Aegisub's own defaults, in a script of 1080 points)
        val from = (high / 1080.0).let { AssStyle().scaled(it, it) }
        var name = "نمط جديد"; var k = 2
        while (all(kept).any { it.name == name }) name = "نمط جديد ${k++}"
        put(kept, all(kept) + from.copy(name = name)); editing = Which(name, kept)
    }
    fun copy(s: AssStyle, kept: Boolean) { val c = s.copy(name = free(kept, s.name)); val l = all(kept).toMutableList(); l.add(l.indexOfLast { it.name == s.name } + 1, c); put(kept, l); editing = Which(c.name, kept) }
    /** From the one place into the other; [instead]: in place of the one of its name there. */
    fun take(s: AssStyle, toKept: Boolean, instead: Boolean) {
        val l = all(toKept); val at = l.indexOfLast { it.name == s.name }
        put(toKept, if (at >= 0 && instead) l.toMutableList().also { it[at] = s } else l + s.copy(name = free(toKept, s.name)))
        vm.message = if (toKept) "نُسخ النمط ${Words.apart(s.name)} إلى المخزن" else "نُسخ النمط ${Words.apart(s.name)} إلى الملف"
    }
    fun takes(s: AssStyle, toKept: Boolean) { if (all(toKept).any { it.name == s.name }) asked = Asked.Same(s, toKept) else take(s, toKept, instead = false) }
    fun delete(s: AssStyle, kept: Boolean, lines: Int) {
        val rest = all(kept).filter { it.name != s.name }
        val to = rest.firstOrNull()
        if (!kept && to == null) return
        put(kept, rest, if (lines > 0 && to != null) mapOf(s.name to to.name) else emptyMap())
        if (editing == Which(s.name, kept)) editing = null
        vm.message = "حُذف النمط ${Words.apart(s.name)}" + if (lines > 0 && to != null) "، وانتقلت أسطره إلى ${Words.apart(to.name)}" else ""
    }
    fun move(s: AssStyle, kept: Boolean, to: (Int, Int) -> Int) {
        val l = all(kept); val at = l.indexOfLast { it.name == s.name }; val n = to(at, l.lastIndex).coerceIn(0, l.lastIndex)
        if (at >= 0 && n != at) put(kept, l.toMutableList().also { it.add(n, it.removeAt(at)) })
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val kept = tab == 1
        if (uri != null) scope.launch {
            val got = withContext(Dispatchers.IO) {
                runCatching {
                    val b = Saf.readBytes(context, uri)
                    Saf.displayName(context, uri) to AssStylesFile.parse(SeEncoding.read(b, SeEncoding.detect(b)))
                }.getOrNull()
            }
            if (got == null || got.second.styles.isEmpty()) vm.message = "لا أنماط في الملف المحدد"
            else asked = Asked.From(got.first, got.second, kept)
        }
    }
    // the storage given out as a file, of styles for a film so many points high
    var measure by remember { mutableStateOf(0) }
    fun given(uri: Uri?, asScript: Boolean) {
        val now = shelf.styles; val name = shelf.name; val to = measure
        if (uri == null || now.isEmpty() || to <= 0) return
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    val out = now.map { StyleShelf.taken(it, to) }
                    // (as wide as the open script's picture is, for its height)
                    val text = if (asScript) AssStylesFile.script(outside(name), out, Math.round(head.playRes.first * to / high.toDouble()).toInt(), to) else AssStylesFile.sty(out, to)
                    if (Saf.overwrite(context, uri, ("\uFEFF" + text).toByteArray())) Saf.displayName(context, uri) else null
                }.getOrNull()
            }
            vm.message = if (done == null) "تعذر حفظ الملف" else "صُدّر المخزن إلى الملف ${Words.file(done)}"
        }
    }
    val saveSty = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { given(it, false) }
    val saveAss = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SubFormat.ASSA.mime)) { given(it, true) }

    val list: @Composable (Modifier) -> Unit = { mod ->
        Headed(mod, head = {
            Column(Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                    Column(Modifier.weight(1f)) {
                        Text(swashTitle("الأنماط"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Hint(Words.file(ed.fileName), maxLines = 1)
                    }
                    GlassPlate {
                        if (tab == 0) PlateButton(AppIcons.Undo, "تراجع", ed.canUndo) { ed.undo() }
                        PlateButton(AppIcons.Plus, "نمط جديد") { fresh(tab == 1) }
                    }
                    Spacer(Modifier.width(8.dp))
                    val at = remember { arrayOfNulls<Rect>(1) }
                    GlassPlate(Modifier.onGloballyPositioned { if (it.isAttached) at[0] = it.boundsInRoot() }) { PlateButton(Icons.Filled.MoreVert, "خيارات") { more.show(at[0], null) } }
                    Spacer(Modifier.width(4.dp))
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.padding(horizontal = 8.dp)) { Segmented(listOf(0 to "في الملف ${ed.styles.size}", 1 to "المخزن ${shelf.styles.size}"), tab) { tab = it } }
                // which of the storages
                AnimatedVisibility(tab == 1, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                    val at = remember { arrayOfNulls<Rect>(1) }
                    val sign = androidx.compose.ui.graphics.vector.rememberVectorPainter(AppIcons.Storage)
                    Row(
                        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp).onGloballyPositioned { if (it.isAttached) { at[0] = it.boundsInRoot(); if (storages.anchor.motion.up) storages.anchor.at = at[0] } }.height(42.dp)
                            .tapped("المخزن: ${storage(shelf.name)}", ROW_CORNER, restLight = 0.055f) { storages.show(at[0], null, IconFace(sign, 19.dp, starts = 21.5.dp)) }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(sign, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(Words.apart(storage(shelf.name)), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }) { room ->
            val state = rememberLazyGridState()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyVerticalGrid(
                    GridCells.Adaptive(300.dp), Modifier.widthIn(max = 900.dp).fillMaxSize().underHead(room) { if (state.firstVisibleItemIndex > 0) 1e4f else state.firstVisibleItemScrollOffset.toFloat() }, state,
                    contentPadding = remember(room, chrome) { room.over(start = 14.dp, end = 14.dp, top = 6.dp, bottom = chrome.bottom) }, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val kept = tab == 1
                    val those = all(kept)
                    if (those.isEmpty()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) { CenterNote("هذا المخزن فارغ. انسخ إليه أنماطًا من الملف، أو استوردها من ملف آخر.") }
                    itemsIndexed(those, key = { k, s -> "$kept $k ${s.name}" }) { _, s ->
                        StyleCard(vm, s, lines = if (kept) null else ed.styleUses[s.name] ?: 0, on = two && shown == Which(s.name, kept), onMenu = { menu.show(it, Which(s.name, kept)) }, onTake = if (kept) ({ takes(s, toKept = false) }) else null) { editing = Which(s.name, kept) }
                    }
                }
            }
        }
    }
    val editor: @Composable (Which, Boolean, Modifier) -> Unit = { w, back, mod ->
        find(w)?.let { s ->
            vm.stylePreview
            val own = vm.s.stylePreviewText.trim()
            val words = own.ifEmpty { remember(w, ed.cues.size) { wordsOf(ed, if (w.kept) null else w.name) } }
            val lines = ed.styleUses[w.name] ?: 0
            StyleEditor(
                vm, s, words.replace("\\N", "\n"), if (w.kept) "المخزن: ${storage(shelf.name)}" else if (lines == 0) "غير مستخدم في الملف" else Words.lines(lines), still, mod, undoes = !w.kept,
                onBack = if (back) ({ editing = null }) else null, onName = { asked = Asked.Name(s, w.kept) }, onMenu = { menu.show(it, w) }, onAddFont = onAddFont
            ) { to, key -> if (w.kept) put(true, all(true).map { if (it.name == w.name) to else it }) else ed.editStyle(w.name, to, key) }
        }
    }

    if (two) Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
        list(Modifier.weight(0.42f).fillMaxHeight())
        Box(Modifier.weight(0.58f).fillMaxHeight()) { if (shown != null) androidx.compose.runtime.key(shown) { editor(shown, false, Modifier.fillMaxSize()) } }
    } else SlideStack(page = editing, onBack = { editing = null }, base = { list(Modifier.fillMaxSize().padding(start = chrome.start)) }) { w -> editor(w, true, Modifier.fillMaxSize().padding(start = chrome.start)) }

    // ------------------------------------------------------------------ the menus

    @Composable fun Menu(m: PageMenu, title: String, wide: androidx.compose.ui.unit.Dp = 270.dp, content: @Composable () -> Unit) {
        GlassPopup(m.open, m.anchor, onDismiss = { m.open = false }, look = remember(wide) { PopupLook(title = title) { room -> wide.coerceAtMost(room.width) } }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp)) { content() }
        }
        BackHandler(enabled = m.open) { m.open = false }
    }
    fun row(m: PageMenu, icon: ImageVector, title: String, enabled: Boolean = true, value: String? = null, act: () -> Unit) = EditorTool(icon, title, enabled, value) { m.open = false; act() }
    Menu(menu, "النمط") {
        val w = menu.of
        val s = w?.let { find(it) }
        if (w != null && s != null) {
            val lines = if (w.kept) 0 else ed.styleUses[s.name] ?: 0
            val l = all(w.kept)
            PanelRow(row(menu, AppIcons.EditNote, "إعادة تسمية") { asked = Asked.Name(s, w.kept) }, row = 0) { menu.open = false; asked = Asked.Name(s, w.kept) }
            for ((k, t) in listOf(
                row(menu, AppIcons.Copy, "إنشاء نسخة") { copy(s, w.kept) },
                if (w.kept) row(menu, AppIcons.Subtitles, "نسخ إلى الملف") { takes(s, toKept = false) } else row(menu, AppIcons.Storage, "نسخ إلى المخزن") { takes(s, toKept = true) }
            ).withIndex()) PanelRow(t, row = k + 1) { t.action() }
            if (!w.kept) row(menu, AppIcons.SelectLines, "تحديد أسطره", lines > 0, Words.num(lines)) { ed.markOnly(ed.cues.indices.filter { ed.styleName(ed.cues[it].e) == s.name }); onLines() }.let { t -> PanelRow(t) { t.action() } }
            PanelLine()
            for (t in listOf(
                row(menu, AppIcons.ToTop, "نقل إلى الأول", l.firstOrNull()?.name != s.name) { move(s, w.kept) { _, _ -> 0 } },
                row(menu, Icons.Filled.KeyboardArrowUp, "نقل لأعلى", l.firstOrNull()?.name != s.name) { move(s, w.kept) { at, _ -> at - 1 } },
                row(menu, Icons.Filled.KeyboardArrowDown, "نقل لأسفل", l.lastOrNull()?.name != s.name) { move(s, w.kept) { at, _ -> at + 1 } },
                row(menu, AppIcons.ToEnd, "نقل إلى الأخير", l.lastOrNull()?.name != s.name) { move(s, w.kept) { _, n -> n } }
            )) PanelRow(t, high = 40.dp) { t.action() }
            PanelLine()
            row(menu, Icons.Filled.Delete, "حذف", w.kept || l.size > 1) { asked = Asked.Delete(s, w.kept, lines) }.let { t -> PanelRow(t) { t.action() } }
        }
    }
    Menu(more, "الأنماط", 300.dp) {
        val kept = tab == 1
        val rows = if (kept) listOf(
            row(more, AppIcons.FileOpen, "استيراد من ملف") { openFile.launch(SUBTITLE_TYPES) },
            row(more, AppIcons.SaveTo, "تصدير المخزن", shelf.styles.isNotEmpty()) { asked = Asked.Out },
            row(more, AppIcons.Subtitles, "نسخ الكل إلى الملف", shelf.styles.isNotEmpty()) { asked = Asked.From(storage(shelf.name), AssStylesFile(all(true), high), kept = false) },
            row(more, AppIcons.Sort, "فرز أبجدي", shelf.styles.size > 1) { put(true, all(true).sortedBy { it.name.lowercase() }) }
        ) else listOf(
            row(more, AppIcons.FileOpen, "استيراد من ملف") { openFile.launch(SUBTITLE_TYPES) },
            row(more, AppIcons.Storage, "نسخ الكل إلى المخزن") {
                // (of those of the same names, the file's own take their place)
                val names = ed.styles.map { it.name }.toSet()
                put(true, all(true).filter { it.name !in names } + ed.styles)
                vm.message = "نُسخت أنماط الملف إلى المخزن ${Words.apart(storage(shelf.name))}"
            },
            row(more, AppIcons.Sort, "فرز أبجدي", ed.styles.size > 1) { put(false, ed.styles.sortedBy { it.name.lowercase() }) }
        )
        rows.forEachIndexed { k, t -> PanelRow(t, row = k) { t.action() } }
    }
    // (as wide as the row it comes out of)
    Menu(storages, "المخازن", with(androidx.compose.ui.platform.LocalDensity.current) { storages.anchor.at?.width?.toDp() } ?: 300.dp) {
        for (n in shelf.names) PanelChoice(storage(n), null, n == shelf.name) { storages.open = false; editing = null; shelf.open(n) }
        Spacer(Modifier.height(4.dp))
        PanelRow(EditorTool(AppIcons.Plus, "مخزن جديد", primary = true)) { storages.open = false; asked = Asked.Storage }
        if (shelf.name != StyleShelf.FIRST) PanelRow(EditorTool(Icons.Filled.Delete, "حذف المخزن الحالي")) { storages.open = false; asked = Asked.NoStorage }
    }

    // ------------------------------------------------------------------ what is asked first

    val quit = LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { asked = null }
    when (val a = asked) {
        null -> {}
        is Asked.Name -> {
            var text by remember(a) { mutableStateOf(a.style.name) }
            val name = AssStyle.clean(text)
            val taken = name != a.style.name && all(a.kept).any { it.name == name }
            val lines = if (a.kept) 0 else ed.styleUses[a.style.name] ?: 0
            LiquidDialog(
                onDismissRequest = { asked = null }, title = swashTitle("اسم النمط"), description = if (lines > 0) "تبقى أسطره (${Words.num(lines)}) عليه بالاسم الجديد." else null,
                actions = listOf(quit, LiquidDialogAction("حفظ", DialogActionStyle.Solid, enabled = name.isNotEmpty() && !taken) {
                    asked = null
                    if (name != a.style.name) {
                        val to = a.style.copy(name = name)
                        if (a.kept) put(true, all(true).map { if (it.name == a.style.name) to else it }) else ed.editStyle(a.style.name, to)
                        if (editing == Which(a.style.name, a.kept)) editing = Which(name, a.kept)
                    }
                })
            ) { NameField(text, if (taken) "يوجد نمط بهذا الاسم" else null) { text = it } }
        }
        is Asked.Delete -> LiquidDialog(
            onDismissRequest = { asked = null }, title = swashTitle("حذف النمط؟"),
            description = when {
                a.kept -> "يُحذف النمط ${Words.apart(a.style.name)} من المخزن نهائيًا."
                a.lines > 0 -> "يُستخدم النمط ${Words.apart(a.style.name)} في ${Words.ofLines(a.lines)}، وتنتقل بعد حذفه إلى النمط ${Words.apart(ed.styles.firstOrNull { it.name != a.style.name }?.name ?: "")}. يمكن التراجع."
                else -> "يُحذف النمط ${Words.apart(a.style.name)} من الملف، ويمكن التراجع."
            },
            actions = listOf(quit, LiquidDialogAction("حذف", DialogActionStyle.Destructive) { asked = null; delete(a.style, a.kept, a.lines) })
        )
        is Asked.Same -> LiquidDialog(
            onDismissRequest = { asked = null }, title = swashTitle("يوجد نمط بهذا الاسم"),
            description = if (a.kept) "في المخزن نمط باسم ${Words.apart(a.style.name)}." else "في الملف نمط باسم ${Words.apart(a.style.name)}" + (ed.styleUses[a.style.name]?.let { "، ويُستخدم في ${Words.ofLines(it)}." } ?: "."),
            actions = listOf(
                LiquidDialogAction("استبدال", DialogActionStyle.Solid) { asked = null; take(a.style, a.kept, instead = true) },
                LiquidDialogAction("إضافة باسم آخر", DialogActionStyle.Quiet) { asked = null; take(a.style, a.kept, instead = false) }, quit
            )
        )
        is Asked.From -> StylesFrom(vm, a, high, all(a.kept), onClose = { asked = null }) { picked, instead, into ->
            asked = null
            if (a.kept) {
                editing = null
                val n = shelf.takeIn(picked, high, instead, into)
                vm.message = if (n == 0) "الأنماط المحددة موجودة في المخزن كما هي" else "أُضيف إلى المخزن ${Words.apart(storage(shelf.name))}: ${stylesOf(n)}"
            } else {
                val l = AssStylesFile.joined(ed.styles, picked, instead)
                val n = l.withIndex().count { (k, s) -> ed.styles.getOrNull(k) != s }
                ed.restyle(l)
                tab = 0
                vm.message = if (n == 0) "الأنماط المحددة موجودة في الملف كما هي" else "أُضيف إلى الملف ${stylesOf(n)} (يمكن التراجع)"
            }
        }
        Asked.Out -> StylesOut(storage(shelf.name), shelf.styles, high, onClose = { asked = null }) { asScript, to ->
            asked = null; measure = to
            if (asScript) saveAss.launch(outside(shelf.name) + ".ass") else saveSty.launch(outside(shelf.name) + ".sty")
        }
        Asked.Storage -> {
            var text by remember { mutableStateOf("") }
            val name = StyleShelf.named(text)
            val taken = name.isNotEmpty() && shelf.names.any { it.equals(name, true) || storage(it) == name }
            LiquidDialog(
                onDismissRequest = { asked = null }, title = swashTitle("مخزن جديد"), description = "لكل عمل أو سلسلة مخزن بأنماطها.",
                actions = listOf(quit, LiquidDialogAction("إنشاء", DialogActionStyle.Solid, enabled = name.isNotEmpty() && !taken) { asked = null; shelf.create(text) })
            ) { NameField(text, if (taken) "يوجد مخزن بهذا الاسم" else null) { text = it } }
        }
        Asked.NoStorage -> LiquidDialog(
            onDismissRequest = { asked = null }, title = swashTitle("حذف المخزن؟"), description = "يُحذف المخزن ${Words.apart(shelf.name)} وما فيه من أنماط (${shelf.styles.size}) نهائيًا، ولا تتأثر الملفات.",
            actions = listOf(quit, LiquidDialogAction("حذف", DialogActionStyle.Destructive) { asked = null; editing = null; shelf.delete(shelf.name) })
        )
    }
}

/** What a storage is called on the page, and as a file. */
private fun storage(n: String) = if (n == StyleShelf.FIRST) "الافتراضي" else n
private fun outside(n: String) = if (n == StyleShelf.FIRST) StyleShelf.FIRST_FILE else n
private fun stylesOf(n: Int) = Words.count(n, "نمط واحد", "نمطان", "أنماط", "نمطًا", "نمط")

@Composable
private fun NameField(text: String, wrong: String?, onText: (String) -> Unit) {
    OutlinedTextField(text, { onText(it.replace('\n', ' ')) }, singleLine = true, isError = wrong != null, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(), supportingText = if (wrong != null) ({ Text(wrong) }) else null, textStyle = fieldStyle())
}

/** A style as it is on the film, its name and its measures, and what may be done with it. */
@Composable
private fun StyleCard(vm: MainViewModel, s: AssStyle, lines: Int?, on: Boolean, onMenu: (Rect?) -> Unit, onTake: (() -> Unit)?, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ed = vm.editor
    val words = remember(s.name, ed.cues.size, lines) { wordsOf(ed, if (lines == null) null else s.name).substringBefore('\n').take(48) }
    val at = remember { arrayOfNulls<Rect>(1) }
    Column(
        Modifier.fillMaxWidth().glassCard(RoundedCornerShape(24.dp), refract = false)
            .drawBehind { if (on) { val w = 1.6.dp.toPx(); drawRoundRect(scheme.primary, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(24.dp.toPx() - w / 2), Stroke(w)) } }
            .tapped(null, 24.dp) { onOpen() }.padding(8.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) { StyleSample(s, vm, maxWidth, 66.dp, words = words, corner = 17.dp) }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Words.apart(s.name), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Hint("${Words.apart(s.font)} • ${AssWords.number(s.size)}" + if (lines == null) "" else " • " + if (lines == 0) "غير مستخدم" else Words.lines(lines), maxLines = 1)
            }
            if (onTake != null) IconButton(onClick = onTake) { Icon(AppIcons.Subtitles, "نسخ إلى الملف", tint = scheme.primary) }
            IconButton(onClick = { onMenu(at[0]) }, modifier = Modifier.onGloballyPositioned { if (it.isAttached) at[0] = it.boundsInRoot() }) { Icon(Icons.Filled.MoreVert, "خيارات النمط ${s.name}", tint = scheme.onSurfaceVariant) }
        }
    }
}

/**
 * The styles of another file: which of them to take, where to, and whether they take the place of those of the same names. A storage of
 * Aegisub's (.sty) comes as a storage of its own unless the open one is said; and as it does not say what picture it was measured on,
 * that is asked for with it.
 */
@Composable
private fun StylesFrom(vm: MainViewModel, from: Asked.From, high: Int, now: List<AssStyle>, onClose: () -> Unit, onTake: (List<AssStyle>, instead: Boolean, into: String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val all = from.file.styles
    var made by remember(from) { mutableStateOf(from.file.high ?: AssStylesFile.madeFor(all, high)) }
    val heights = remember(from) { heights(high, made) }
    val styles = remember(from, made, high) { val k = high.toDouble() / made; if (made == high) all else all.map { it.scaled(k, k) } }
    val picked = remember(from) { mutableStateListOf<String>().also { l -> l.addAll(all.map { it.name }) } }
    var instead by remember(from) { mutableStateOf(false) }
    val own = remember(from) { vm.styleShelf.free(from.name.substringBeforeLast('.')) }
    var fresh by remember(from) { mutableStateOf(from.kept && from.name.endsWith(".sty", true)) }
    val names = remember(now, fresh) { if (fresh) emptySet() else now.mapTo(HashSet()) { it.name } }
    fun pick(n: String, on: Boolean) { if (!on) picked.remove(n) else if (n !in picked) picked.add(n) }
    // (of all of them, picked or not: the row does not come and go as they are)
    val same = all.any { it.name in names }
    val options: @Composable () -> Unit = {
        if (from.kept) Column {
            Segmented(listOf(false to "المخزن الحالي", true to "مخزن جديد"), fresh) { fresh = it }
            Hint("المخزن: ${Words.apart(if (fresh) own else storage(vm.styleShelf.name))}", Modifier.padding(start = 6.dp, top = 5.dp), maxLines = 1)
        }
        if (from.file.high == null) MeasuredFor(made, heights, "لا يذكره ملف الأنماط.") { made = it }
        if (same) SwitchRow("استبدال المتطابق في الاسم", "وإلا أُضيفت بأسماء جديدة", instead) { instead = it }
    }
    val chosen: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (all.size > 1) item(key = "all") {
            val on = picked.size == all.size
            fun turn(to: Boolean) { picked.clear(); if (to) picked.addAll(all.map { it.name }) }
            Row(Modifier.fillMaxWidth().height(48.dp).tapped(null, 16.dp) { turn(!on) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                LiquidCheckbox(on, { turn(it) })
                Spacer(Modifier.width(10.dp))
                Text("الكل", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(if (on) Words.num(all.size) else "${Words.num(picked.size)} من ${Words.num(all.size)}", Modifier.padding(end = 6.dp), fontSize = 13.sp, color = scheme.onSurfaceVariant)
            }
        }
        itemsIndexed(styles, key = { k, s -> "$k ${s.name}" }) { _, s ->
            val on = s.name in picked
            Row(
                Modifier.fillMaxWidth().height(54.dp).tapped(null, 16.dp) { pick(s.name, !on) }.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidCheckbox(on, { pick(s.name, it) })
                Spacer(Modifier.width(10.dp))
                StyleSample(s, vm, 56.dp, 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Words.apart(s.name), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${Words.apart(s.font)} • ${AssWords.number(s.size)}" + if (s.name !in names) "" else if (from.kept) " • موجود في المخزن" else " • موجود في الملف",
                        fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    // on a phone's side what is chosen lies beside the styles, not over them
    val beside = LocalChrome.current.short && (from.kept || from.file.high == null || same)
    LiquidDialog(
        onDismissRequest = onClose, title = swashTitle("استيراد الأنماط"), description = Words.file(from.name), maxWidth = if (beside) 660.dp else 440.dp,
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { onClose() },
            LiquidDialogAction("استيراد", DialogActionStyle.Solid, enabled = picked.isNotEmpty()) { onTake(styles.filter { it.name in picked }, instead, if (fresh) own else null) }
        )
    ) {
        if (beside) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { options() }
            LazyColumn(Modifier.weight(1f)) { chosen() }
        } else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
            item(key = "options") { Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { options() } }
            chosen()
        }
    }
}

/** The heights to choose from: those films are worked on at, the open script's, and the one found. */
private fun heights(own: Int, found: Int = own) = listOf(480, 720, 1080, own, found).distinct().sorted()

/** How high the picture is that a file's styles are measured on. */
@Composable
private fun MeasuredFor(high: Int, among: List<Int>, note: String?, modifier: Modifier = Modifier, onHigh: (Int) -> Unit) {
    Column(modifier) {
        Label("المقاسات لفيديو بارتفاع", Modifier.padding(start = 6.dp, bottom = 6.dp), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Segmented(among.map { it to "$it" }, high, small = true, onSelect = onHigh)
        if (note != null) Hint(note, Modifier.padding(start = 6.dp, top = 5.dp))
    }
}

/** A storage as a file: one of Aegisub's own, or a script styles are taken from. */
@Composable
private fun StylesOut(name: String, styles: List<AssStyle>, high: Int, onClose: () -> Unit, onGive: (asScript: Boolean, high: Int) -> Unit) {
    var script by remember { mutableStateOf(false) }
    var to by remember { mutableStateOf(high) }
    LiquidDialog(
        onDismissRequest = onClose, title = swashTitle("تصدير المخزن"), description = "${Words.apart(name)} • ${stylesOf(styles.size)}",
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { onClose() },
            LiquidDialogAction("تصدير", DialogActionStyle.Solid) { onGive(script, to) }
        )
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelChoice("مخزن Aegisub", "يُنسخ إلى مجلد مخازنه:\n${Words.ltr("%APPDATA%\\Aegisub\\catalog")}", !script, sign = "STY") { script = false }
            PanelChoice("ملف ترجمة", "أنماط بلا أسطر، يستوردها Aegisub وSubtitle Edit.", script, sign = "ASS") { script = true }
            MeasuredFor(to, remember(high) { heights(high) }, null, Modifier.padding(top = 4.dp)) { to = it }
        }
    }
}
