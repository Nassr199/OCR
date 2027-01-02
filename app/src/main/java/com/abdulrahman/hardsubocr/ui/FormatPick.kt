package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.ui.theme.Label

// ============================================================================ what a subtitle is worked on as (3.0.59)
//
// Two people come to the editor: one for a line's text and its times, and one for how it looks as well. A SubRip file has nothing of the
// latter, and its editor says nothing of it; in an ASS script the styles and the tags are there. The format says which it is: chosen on
// the start page for what is new, seen beside the file's name, and changed from there.

/** A format in three letters, as its file ends. */
internal val SubFormat.short: String get() = ext.drop(1).uppercase()

internal fun SubFormat.says(): String = when (this) {
    SubFormat.SUBRIP -> "النص والتوقيت. أوسع الصيغ قبولًا."
    SubFormat.ASSA -> "النص والتوقيت مع الأنماط والوسوم: الخط واللون والموضع والحركة."
    SubFormat.WEBVTT -> "النص والتوقيت لفيديو صفحات الويب."
}

/** The format beside the file's name; its glass grows into the others. */
@Composable
internal fun FormatButton(vm: MainViewModel) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val anchor = rememberPopupAnchor()
    var open by remember { mutableStateOf(false) }
    val rich = ed.format == SubFormat.ASSA
    val ink = if (rich) scheme.primary else scheme.onSurface
    val measurer = rememberTextMeasurer(3)
    val style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, textDirection = TextDirection.Ltr, color = Color.Unspecified)
    val said = remember(ed.format, style, measurer) { measurer.measure(ed.format.short, style, softWrap = false, maxLines = 1) }
    val down = androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.KeyboardArrowDown)
    val face = remember(said, down) {
        PopupFace { g, a, _, t, c, _ ->
            val gone = 1f - smoothstep(0.1f, 0.4f, t)
            if (gone <= 0.004f) return@PopupFace
            val y = a.center.y.coerceIn(g.rect.top + a.height / 2f, maxOf(g.rect.top + a.height / 2f, g.rect.bottom - a.height / 2f))
            val s = 14.dp.toPx(); val all = said.size.width + s
            drawText(said, c, Offset(a.center.x - all / 2f + s - 1.dp.toPx(), y - said.size.height / 2f), alpha = gone)
            translate(a.center.x - all / 2f - 2.dp.toPx(), y - s / 2f) { with(down) { draw(androidx.compose.ui.geometry.Size(s, s), alpha = 0.7f * gone, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c)) } }
        }
    }
    PopupButton(anchor, "صيغة الترجمة: ${ed.format.short}", onOpen = { open = true }, modifier = Modifier.size(54.dp, 24.dp), ink = ink, face = face)
    GlassPopup(open, anchor, onDismiss = { open = false }, look = remember { PopupLook(title = "صيغة الترجمة") { room -> 322.dp.coerceAtMost(room.width) } }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("صيغة الترجمة", Modifier.padding(start = 4.dp, bottom = 2.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            for (f in SubFormat.entries) PanelChoice(f.title, f.says(), f == ed.format, sign = f.short) {
                open = false
                if (f != ed.format) { ed.convertTo(f); vm.message = "أصبحت الترجمة بصيغة ${f.short} (يمكن التراجع)" }
            }
            ToolNote(if (rich) "عند التحويل من ASS تُحذف الأنماط وما لا تدعمه الصيغة الأخرى من وسوم، ويمكن التراجع. يُحفظ الناتج في ملف جديد." else "يبقى النص والتوقيت كما هما، وتُكتب أوقات ASS بأجزاء المئة من الثانية. يُحفظ الناتج في ملف جديد.")
        }
    }
}

/** On the start page: what the next subtitle is worked on as. */
@Composable
internal fun WorkAs(ass: Boolean, onChoose: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    SectionCard("صيغة العمل", "", modifier, icon = AppIcons.Styles) {
        LiquidTiles(
            listOf(TileSpec("", "SRT", "النص والتوقيت", icon = AppIcons.Subtitles), TileSpec("", "ASS", "مع الأنماط والوسوم", icon = AppIcons.Tags)),
            if (ass) 1 else 0, enabled = true
        ) { onChoose(it == 1) }
        Spacer(Modifier.height(10.dp))
        Hint(
            if (ass) "للترجمة المنسّقة: الخط واللون والموضع والحركة، لكل نمط أو سطر أو كلمة. تُفتح بها نتائج الاستخراج وملفات SRT، ويُحفظ الناتج في ملف جديد."
            else "للترجمة المعتادة: تحرير النص وضبط التوقيت والمزامنة، في أوسع الصيغ قبولًا."
        )
    }
}
