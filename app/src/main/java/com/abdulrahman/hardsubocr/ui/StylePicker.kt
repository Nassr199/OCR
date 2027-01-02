package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.data.FontShelf

// ============================================================================ the style of a line, among those of its file (3.0.59)

@Stable
internal class StylePicker {
    val anchor = PopupAnchor()
    var open by mutableStateOf(false); private set
    fun show() { open = true }
    fun shut() { open = false }
}

/** The grey of a film's picture, behind letters shown in their own look. */
internal val FILM_GREY = Brush.linearGradient(listOf(Color(0xFF6A7682), Color(0xFF3B444E)))

/**
 * Words in the look of a style, on the grey of a film: as libass draws them ([AssPictures]); before they are drawn, or where there is no
 * libass, by the app's own letters.
 */
@Composable
internal fun StyleSample(s: AssStyle, vm: MainViewModel, wide: Dp, high: Dp, modifier: Modifier = Modifier, words: String = "نص", corner: Dp = 10.dp) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val w = with(density) { wide.roundToPx() }; val h = with(density) { high.roundToPx() }
    val v = vm.fonts.version
    val pic by androidx.compose.runtime.produceState(vm.samples.kept(s, words, w, h), s, words, w, h, v) { value = vm.samples.of(s, words, w, h) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
    val i = pic
    if (i != null) Box(modifier.size(wide, high).clip(shape).drawBehind { drawRect(FILM_GREY); drawImage(i) })
    else LettersOf(s, vm.fonts, modifier.size(wide, high).clip(shape), words, (high.value * 0.45f).coerceIn(12f, 26f))
}

/** A few letters in the look of a style, by the app's own means. */
@Composable
private fun LettersOf(s: AssStyle, fonts: FontShelf, modifier: Modifier, words: String, sp: Float) {
    val face = rememberFace(s.font, fonts)
    val measurer = rememberTextMeasurer(2)
    val lines = listOfNotNull(TextDecoration.Underline.takeIf { s.underline }, TextDecoration.LineThrough.takeIf { s.strikeout })
    val style = TextStyle(
        fontSize = sp.sp, fontWeight = if (s.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (s.italic) FontStyle.Italic else null, fontFamily = face?.let { FontFamily(it) },
        textDecoration = if (lines.isEmpty()) null else TextDecoration.combine(lines)
    )
    Box(
        modifier.drawWithCache {
            val t = measurer.measure(words.replace('\n', ' '), style, softWrap = false, maxLines = 1)
            val at = Offset((size.width - t.size.width) / 2f, (size.height - t.size.height) / 2f)
            // the border and the shadow by the letters' own size, as they are in the script
            val k = sp.sp.toPx() / s.size.toFloat().coerceAtLeast(1f)
            val edge = (s.outlineWidth.toFloat() * k * 2f).coerceIn(0f, 7.dp.toPx()); val far = (s.shadowDepth.toFloat() * k).coerceIn(0f, 4.dp.toPx())
            val fit = ((size.width - 8.dp.toPx()) / t.size.width.coerceAtLeast(1)).coerceAtMost(1f)
            onDrawBehind {
                drawRect(FILM_GREY)
                scale(fit, fit) {
                    val out = Stroke(edge, join = StrokeJoin.Round)
                    if (s.border == AssStyle.OUTLINE) {
                        // (a way of drawing that is not said stays as it was last)
                        if (far > 0.2f) { drawText(t, assColor(s.shadow), at + Offset(far, far), drawStyle = Fill); if (edge > 0.2f) drawText(t, assColor(s.shadow), at + Offset(far, far), drawStyle = out) }
                        if (edge > 0.2f) drawText(t, assColor(s.outline), at, drawStyle = out)
                    } else drawRect(assColor(if (s.border == AssStyle.BOX) s.outline else s.shadow), at - Offset(4.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(t.size.width + 8.dp.toPx(), t.size.height.toFloat()))
                    drawText(t, assColor(s.primary), at, drawStyle = Fill)
                }
            }
        }
    )
}

/** All the styles of the file, out of the button of the line's own: one is given to the line, or to all the lines picked. */
@Composable
internal fun StylesPopup(vm: MainViewModel, ui: EditorPlayerUi, hasFilm: Boolean, picker: StylePicker = vm.stylePicker, hands: LineHands = vm.hands, /** Null: an example, whose styles are the file's. */ onManage: (() -> Unit)?) {
    val ed = hands.ed
    LaunchedEffect(picker) { androidx.compose.runtime.snapshotFlow { hands.lines.isEmpty() || ed.head == null }.collect { if (it) picker.shut() } }
    GlassPopup(
        visible = picker.open, anchor = picker.anchor, onDismiss = picker::shut,
        look = remember(hasFilm, ui) { PopupLook(title = "الأنماط", dims = if (hasFilm) 0f else 0.16f, through = if (hasFilm) ({ ui.kept() }) else null) { room -> 322.dp.coerceAtMost(room.width) } }
    ) {
        val scheme = MaterialTheme.colorScheme
        val styles = ed.styles
        val uses = ed.styleUses
        val now = hands.lines.map { k -> ed.cues.getOrNull(k)?.e?.let(ed::styleName) }.distinct().singleOrNull()
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            val list = rememberLazyListState()
            LaunchedEffect(picker.open) { if (picker.open) styles.indexOfFirst { it.name == now }.let { if (it > 4) list.scrollToItem(it - 2) } }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp), list) {
                itemsIndexed(styles, key = { k, s -> "$k ${s.name}" }) { _, s ->
                    val on = s.name == now
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).drawBehind { if (on) drawRoundRect(scheme.primary.copy(alpha = 0.16f), cornerRadius = CornerRadius(16.dp.toPx())) }
                            .tapped(null, 16.dp) { ed.assign(hands.lines, s.name); picker.shut() }.padding(start = 8.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StyleSample(s, vm, 56.dp, 38.dp)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Words.apart(s.name), fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.primary else LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${Words.apart(s.font)} • ${AssWords.number(s.size)}", fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (on) Icon(AppIcons.Done, null, Modifier.size(19.dp), tint = scheme.primary)
                        else uses[s.name]?.let { Text(Words.num(it), fontSize = 12.sp, color = scheme.onSurfaceVariant) }
                    }
                }
            }
            if (onManage != null) { PanelLine(); PanelRow(EditorTool(AppIcons.Styles, "إدارة الأنماط", opens = ToolOpens.PAGE)) { picker.shut(); onManage() } }
        }
    }
}

