package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

// ============================================================================ the font of a style, or of some letters (3.0.59)

/** The face of the font called [name], read once and kept; null: it is not there, or not read yet. */
@Composable
internal fun rememberFace(name: String?, fonts: FontShelf): Typeface? {
    val v = fonts.version
    val face by produceState<Typeface?>(null, name, v, fonts.phone.size) { value = if (name == null) null else withContext(Dispatchers.Default) { fonts.ready(); fonts.find(name)?.let(fonts::face) } }
    return face
}

/** The font in use, written in itself, and the way to the others. [name] null: not one and the same everywhere. */
@Composable
internal fun FontRow(name: String?, fonts: FontShelf, to: Any?, /** The font is put into the script, or taken out of it. */ onAttach: ((String, Boolean) -> Unit)? = null, /** The row itself, in the window: where the fonts come out of it. */ onPlace: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null, onOpen: () -> Unit) {
    val ink = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(fonts) { withContext(Dispatchers.Default) { fonts.ready() } }
    val there = name == null || fonts.phone.isEmpty() && fonts.added.isEmpty() || remember(name, fonts.version, fonts.phone.size) { fonts.find(name) != null }
    val face = rememberFace(name, fonts)
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    MadeAtTheTouch(src, to)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().then(if (onPlace == null) Modifier else Modifier.onGloballyPositioned { if (it.isAttached) onPlace(it.boundsInRoot()) })
                .height(46.dp).drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(ROW_CORNER.toPx())) }.tapped("الخط: ${name ?: "خطوط مختلفة"}", ROW_CORNER) { onOpen() }.padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Font, null, Modifier.rowGoes(to).size(20.dp))
            Spacer(Modifier.width(11.dp))
            Text(
                name?.let(Words::apart) ?: "خطوط مختلفة", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = if (face == null) TextStyle.Default else TextStyle(fontFamily = FontFamily(face))
            )
            if (!there) { Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = Amber.ink); Spacer(Modifier.width(4.dp)) }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
        if (!there) { Spacer(Modifier.height(6.dp)); ToolNote("هذا الخط غير موجود على الهاتف، فيُعرض النص هنا بخط بديل قد يختلف حجمه. أضف ملفه لتراه كما هو.", warns = true) }
        // a font this app was given is this app's alone, unless the script takes it along
        if (name != null && onAttach != null && remember(name, fonts.version) { (fonts.added + fonts.film).any { f -> f.faces.any { it.called(name) } } }) {
            val on = remember(name, fonts.version) { fonts.inside.any { f -> f.faces.any { it.called(name) } } }
            val size by produceState(0L, name, fonts.version) { value = withContext(Dispatchers.IO) { fonts.weight(name) * 4 / 3 } }
            Spacer(Modifier.height(4.dp))
            SwitchRow("إرفاق الخط بالملف", "ليظهر في المشغلات التي تدعم الخطوط المرفقة، مثل \u2066mpv\u2069 و\u2066VLC\u2069." + if (size > 0) " يزيد حجم الملف ${Words.size(size)}." else "", on) { onAttach(name, it) }
        }
    }
}

/** How round a row of a page is that something opens out of. */
internal val ROW_CORNER = 15.dp

/** A line to search in a list of the panel. */
@Composable
internal fun PanelSearch(value: String, hint: String, onWrites: (Boolean) -> Unit = {}, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().height(42.dp).onFocusChanged { onWrites(it.isFocused) }, singleLine = true, cursorBrush = SolidColor(scheme.primary),
        textStyle = fieldStyle(MaterialTheme.typography.bodyLarge.copy(color = ink, fontSize = 15.sp, textDirection = TextDirection.Content)),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        decorationBox = { inner ->
            Row(Modifier.drawBehind { drawRoundRect(ink.copy(alpha = 0.07f), cornerRadius = CornerRadius(21.dp.toPx())) }.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Search, null, Modifier.size(19.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Label(hint, fontSize = 15.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.8f))
                    inner()
                }
                if (value.isNotEmpty()) Box(Modifier.size(34.dp).tapped("مسح", 17.dp) { onChange("") }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(17.dp), tint = scheme.onSurfaceVariant) }
            }
        }
    )
}

/** A row of the list of fonts: the heading of a part of it, or a font: [name] as a style says it, and what it is here (null: it is not on this phone). */
private class FontAt(val part: String, val name: String?, val font: FontShelf.Font?)

/**
 * The fonts there are, each written in itself and in the list once: those the file's styles use first, whether they are on the phone
 * or not, then those added and those inside the script, then the phone's own, those with Arabic letters before the others.
 *
 * 3.0.60: one that is touched is taken at once and the list stays: it is seen on the line, beside the list, and another can be tried
 * (Aegisub's own list shuts after each). It opens where the font in use is; and what adds one from a file is always under it, whole,
 * however little room there is.
 */
@Composable
internal fun ColumnScope.FontList(fonts: FontShelf, now: String?, inFile: List<String>, /** It is open. */ shown: Boolean, /** It is to be seen, on its way out too. */ seen: () -> Boolean, onAdd: () -> Unit, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(fonts) { withContext(Dispatchers.Default) { fonts.ready() } }
    var query by remember { mutableStateOf("") }
    // 3.0.62: the rows are as they were when it opened until nothing of it is seen any more: no row goes from under a finger, and none
    // on the way back either (one that was chosen went to the head of the list as it shut: every row jumped, and all of it was made anew
    // in the first frame of the way)
    val inUse = (listOfNotNull(now) + inFile).map { it.removePrefix("@") }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    var used by remember { mutableStateOf(inUse) }
    val q = query.trim()
    val rows = remember(used, q, fonts.version, fonts.phone.size, fonts.added.size) {
        fun has(n: String) = q.isEmpty() || n.contains(q, true)
        val first = used.filter(::has).map { FontAt("في الملف", it, fonts.find(it)) }
        val there = first.mapNotNull { it.font?.name?.lowercase() }.toHashSet()
        fun rest(part: String, l: List<FontShelf.Font>) = l.filter { has(it.name) && there.add(it.name.lowercase()) }.map { FontAt(part, it.name, it) }
        val film = rest("في الفيديو", fonts.film)
        val added = rest("مضافة", fonts.inside + fonts.added)
        // (a phone has a font for every script there is: those that have neither Arabic nor Latin letters are not for a subtitle; and of a
        // hundred others the few with Arabic letters stand first)
        val (arabic, latin) = fonts.phone.filter { it.arabic || it.latin }.partition { it.arabic }
        listOf(first, film, added, rest("خطوط الهاتف العربية", arabic), rest(if (arabic.isEmpty()) "خطوط الهاتف" else "خطوط الهاتف الأخرى", latin)).filter { it.isNotEmpty() }.flatMap { listOf(FontAt(it[0].part, null, null)) + it }
    }
    val state = rememberLazyListState()
    // where the font in use is; while one is looked for by its name, from the first
    val all by rememberUpdatedState(rows)
    val own by rememberUpdatedState(now)
    val there by rememberUpdatedState(seen)
    suspend fun toOwn() { val k = all.indexOfFirst { it.name != null && it.name.equals(own, true) }; state.scrollToItem((k - 2).coerceAtLeast(0)) }
    LaunchedEffect(shown, rows.isEmpty()) { if (shown) toOwn() }
    // once it has gone it is made ready for the next time
    LaunchedEffect(inUse) { snapshotFlow { there() }.collectLatest { if (!it) { delay(300); used = inUse; query = ""; withFrameNanos { }; toOwn() } } }
    LaunchedEffect(q) { if (q.isNotEmpty()) state.scrollToItem(0) }
    val removable = fonts.added.isNotEmpty()
    // (the list left while it is written in: the keyboard goes with it, as with any page)
    val writes = remember { booleanArrayOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(shown) { if (!shown && writes[0]) focus.clearFocus() }
    PanelSearch(query, "البحث في الخطوط", { writes[0] = it }) { query = it }
    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp).softEnds(state), state = state, contentPadding = PaddingValues(vertical = 2.dp)) {
        items(rows, key = { if (it.name == null) it.part else "${it.part}/${it.name}" }, contentType = { it.name == null }) { r ->
            if (r.name == null) Label(r.part, Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
            else FontLine(r.name, r.font, fonts, r.name.equals(now, true), removable, { r.font?.let(fonts::remove) }) { onPick(r.name) }
        }
        if (q.isNotEmpty() && rows.isEmpty()) item(key = "none") {
            // (a name may be written that this phone does not have: another player's may)
            PanelRow(EditorTool(AppIcons.Font, "استخدام الاسم «$q»")) { onPick(q) }
        }
    }
    PanelRow(EditorTool(AppIcons.Plus, "إضافة خط من ملف", primary = true)) { onAdd() }
}

/** Where a list goes on, above or below, it fades into the panel it is on: nothing of it is cut off by an edge. */
private fun Modifier.softEnds(state: androidx.compose.foundation.lazy.LazyListState): Modifier = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val h = 18.dp.toPx()
    if (state.canScrollBackward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, h), size = Size(size.width, h), blendMode = BlendMode.DstIn)
    if (state.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height), topLeft = Offset(0f, size.height - h), size = Size(size.width, h), blendMode = BlendMode.DstIn)
}

@Composable
private fun FontLine(name: String, font: FontShelf.Font?, fonts: FontShelf, on: Boolean, /** Some font of the list can be taken away: the rows keep the place of its sign. */ removable: Boolean, onRemove: () -> Unit, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val face by produceState<Typeface?>(null, font) { value = if (font == null) null else withContext(Dispatchers.Default) { fonts.face(font) } }
    val style = if (face == null) TextStyle.Default else TextStyle(fontFamily = FontFamily(face!!))
    Row(
        Modifier.fillMaxWidth().height(46.dp).drawBehind { if (on) drawRoundRect(scheme.primary.copy(alpha = 0.16f), cornerRadius = CornerRadius(14.dp.toPx())) }
            .tapped(null, 14.dp) { onPick() }.semantics { selected = on }.padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(Words.apart(name), Modifier.weight(1f), fontSize = 16.sp, color = if (on) scheme.primary else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
        Spacer(Modifier.width(8.dp))
        when {
            font == null -> Icon(Icons.Filled.Warning, "غير موجود على الهاتف", Modifier.size(16.dp), tint = Amber.ink)
            font.arabic -> Text("أبجد هوّز", fontSize = 16.sp, color = scheme.onSurfaceVariant, maxLines = 1, style = style)
        }
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { if (on) Icon(AppIcons.Done, null, Modifier.size(19.dp), tint = scheme.primary) }
        if (removable) {
            if (font?.from == FontShelf.From.ADDED) Box(Modifier.size(32.dp).tapped("حذف الخط $name", 16.dp) { onRemove() }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant) }
            else Spacer(Modifier.width(32.dp))
        }
    }
}
