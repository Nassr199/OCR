package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.ink
import kotlinx.coroutines.Dispatchers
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
internal fun FontRow(name: String?, fonts: FontShelf, to: Any?, /** The font is put into the script, or taken out of it. */ onAttach: ((String, Boolean) -> Unit)? = null, onOpen: () -> Unit) {
    val ink = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(fonts) { withContext(Dispatchers.Default) { fonts.ready() } }
    val there = name == null || fonts.phone.isEmpty() && fonts.added.isEmpty() || remember(name, fonts.version, fonts.phone.size) { fonts.find(name) != null }
    val face = rememberFace(name, fonts)
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    MadeAtTheTouch(src, to)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(15.dp.toPx())) }.tapped("الخط: ${name ?: "خطوط مختلفة"}", 15.dp) { onOpen() }.padding(start = 12.dp, end = 8.dp),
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
        if (name != null && onAttach != null && remember(name, fonts.version) { fonts.added.any { f -> f.faces.any { it.called(name) } } }) {
            val on = remember(name, fonts.version) { fonts.inside.any { f -> f.faces.any { it.called(name) } } }
            val size by produceState(0L, name, fonts.version) { value = withContext(Dispatchers.IO) { fonts.files(name).sumOf { it.length() } * 4 / 3 } }
            Spacer(Modifier.height(4.dp))
            SwitchRow("إرفاق الخط بالملف", "ليظهر في المشغلات التي تدعم الخطوط المرفقة، مثل \u2066mpv\u2069 و\u2066VLC\u2069." + if (size > 0) " يزيد حجم الملف ${Words.size(size)}." else "", on) { onAttach(name, it) }
        }
    }
}

/** A line to search in a list of the panel. */
@Composable
internal fun PanelSearch(value: String, hint: String, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().height(42.dp), singleLine = true, cursorBrush = SolidColor(scheme.primary),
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

/**
 * The fonts there are, each written in itself: those the file's styles use first, whether they are on the phone or not, then those
 * added and those inside the script, then the phone's own.
 */
@Composable
internal fun FontList(fonts: FontShelf, now: String?, inFile: List<String>, onAdd: () -> Unit, high: Dp = 300.dp, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(fonts) { withContext(Dispatchers.Default) { fonts.ready() } }
    var query by remember { mutableStateOf("") }
    val used = remember(inFile) { inFile.map { it.removePrefix("@") }.distinctBy { it.lowercase() } }
    val q = query.trim()
    fun has(n: String) = q.isEmpty() || n.contains(q, true)
    val state = rememberLazyListState()
    PanelSearch(query, "البحث في الخطوط") { query = it }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = high), state = state, contentPadding = PaddingValues(vertical = 2.dp)) {
        fun part(title: String, list: List<Pair<String, FontShelf.Font?>>, removes: Boolean = false) {
            if (list.isEmpty()) return
            item(key = title) { Label(title, Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary) }
            items(list, key = { "$title/${it.first}" }) { (n, f) -> FontLine(n, f, fonts, n.equals(now, true), if (removes && f != null) ({ fonts.remove(f) }) else null) { onPick(n) } }
        }
        part("في الملف", used.filter(::has).map { it to fonts.find(it) })
        part("مضافة", (fonts.inside + fonts.added).filter { has(it.name) }.distinctBy { it.name }.map { it.name to it }, removes = true)
        // (a phone has a font for every script there is: those that have neither Arabic nor Latin letters are not for a subtitle)
        part("خطوط الهاتف", fonts.phone.filter { has(it.name) && (it.arabic || it.latin) }.map { it.name to it })
        if (q.isNotEmpty() && fonts.all.none { has(it.name) } && used.none(::has)) item(key = "none") {
            // (a name may be written that this phone does not have: another player's may)
            PanelRow(EditorTool(AppIcons.Font, "استخدام الاسم «$q»")) { onPick(q) }
        }
    }
    PanelRow(EditorTool(AppIcons.Plus, "إضافة خط من ملف", primary = true)) { onAdd() }
}

@Composable
private fun FontLine(name: String, font: FontShelf.Font?, fonts: FontShelf, on: Boolean, onRemove: (() -> Unit)?, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val face by produceState<Typeface?>(null, font) { value = if (font == null) null else withContext(Dispatchers.Default) { fonts.face(font) } }
    val style = if (face == null) TextStyle.Default else TextStyle(fontFamily = FontFamily(face!!))
    Row(
        Modifier.fillMaxWidth().height(44.dp).drawBehind { if (on) drawRoundRect(scheme.primary.copy(alpha = 0.16f), cornerRadius = CornerRadius(14.dp.toPx())) }.tapped(null, 14.dp) { onPick() }.padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(Words.apart(name), Modifier.weight(1f), fontSize = 16.sp, color = if (on) scheme.primary else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
        when {
            font == null -> { Icon(Icons.Filled.Warning, "غير موجود على الهاتف", Modifier.size(16.dp), tint = Amber.ink); Spacer(Modifier.width(6.dp)) }
            font.arabic -> { Text("أبجد هوّز", fontSize = 16.sp, color = scheme.onSurfaceVariant, maxLines = 1, style = style); Spacer(Modifier.width(6.dp)) }
        }
        if (on) { Icon(AppIcons.Done, null, Modifier.size(19.dp), tint = scheme.primary); Spacer(Modifier.width(4.dp)) }
        if (onRemove != null && font?.from == FontShelf.From.ADDED) Box(Modifier.size(32.dp).tapped("حذف الخط $name", 16.dp) { onRemove() }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant) }
    }
}
