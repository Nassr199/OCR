package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssHead
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.CueInfo
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.at
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// ============================================================================ a style and all that is in it (3.0.59)
//
// Aegisub's style editor (src/dialog_style_editor.cpp), its fields, their limits and their steps, in its own parts: the font; the
// colours; the margins and the alignment; the borders; the miscellaneous; the preview. The preview stays over them all: the line as
// libass draws it, on the film's own picture; two fingers on it make the letters larger or smaller, one takes them up or down.
//
// 3.0.60: the parts are one page, as they are one window there, each a card of its own: a style is seen whole, and what is set in one
// part is there while another is. The bar over them says where one is and goes to any of them. And while the margins are being set
// they are drawn on the picture.

private enum class StylePart(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    FONT("الخط", AppIcons.Font), COLORS("الألوان", AppIcons.Palette), PLACE("المحاذاة", AppIcons.Place), EDGE("الحدود", AppIcons.Edges), MORE("متنوع", AppIcons.Tune), PREVIEW("المعاينة", AppIcons.Image)
}

internal object StyleWords {
    /** The kinds of border, as the format counts them. */
    val BORDERS = listOf(AssStyle.OUTLINE to "حد", AssStyle.BOX to "صندوق لكل سطر", AssStyle.SHADOW_BOX to "صندوق واحد")
    fun encoding(n: Int): String = when (n) {
        -1 -> "اتجاه النص تلقائي (libass فقط)"; 0 -> "ANSI"; 1 -> "الافتراضي"; 2 -> "رمز"; 77 -> "ماك"; 128 -> "Shift_JIS"; 129 -> "الهانجول"; 130 -> "Johab"; 134 -> "GB2312"
        136 -> "BIG5 صيني"; 161 -> "يونانية"; 162 -> "تركية"; 163 -> "فيتنامية"; 177 -> "عبرية"; 178 -> "عربية"; 186 -> "بلطيقية"; 204 -> "روسية"; 222 -> "تايلاندية"; 238 -> "شرق أوروبا"; 255 -> "OEM"
        else -> ""
    }
}

/**
 * The style [s], of the file or of a storage, and whatever is in it: each change is told at once ([put]; its key the same for as long as a
 * finger is at it). [words]: what it is seen on. [still]: the film's picture. [onBack] null: it stands beside the list.
 */
@Composable
internal fun StyleEditor(
    vm: MainViewModel, s: AssStyle, words: String, says: String, still: Bitmap?, modifier: Modifier, /** The steps taken can be taken back: those in the file. */ undoes: Boolean, onBack: (() -> Unit)?, onName: () -> Unit, onMenu: (Rect?) -> Unit, onAddFont: () -> Unit, put: (AssStyle, Any?) -> Unit
) {
    val chrome = LocalChrome.current
    val scheme = MaterialTheme.colorScheme
    val ed = vm.editor
    val parts = StylePart.entries
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    // where each part begins on the page; and the one the bar was asked for, until a finger takes the page elsewhere
    val tops = remember { IntArray(parts.size) }
    var asked by remember { mutableStateOf<StylePart?>(null) }
    LaunchedEffect(scroll) { scroll.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) asked = null } }
    val near = with(LocalDensity.current) { 64.dp.roundToPx() }
    val part by remember { derivedStateOf {
        val y = scroll.value
        asked ?: if (scroll.maxValue in 1 until Int.MAX_VALUE && y >= scroll.maxValue - 2) parts.last() else parts.last { it.ordinal == 0 || tops[it.ordinal] in 1..y + near }
    } }
    var picking by remember { mutableStateOf(false) }
    var color by rememberSaveable { mutableStateOf(0) }
    val key = remember { arrayOf(Any()) }
    val was = remember(s.name) { s }
    // (each comes out of its row and goes back into it)
    val fonts = remember { PopupAnchor().apply { row = ROW_CORNER } }
    var fontsOpen by remember { mutableStateOf(false) }
    val codes = remember { PopupAnchor().apply { row = ROW_CORNER } }
    var codesOpen by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(s)
    // where the style is seen: what opens lies beside it, and what is chosen there is seen as it is chosen
    val seenAt = remember { arrayOfNulls<Rect>(1) }
    val beside: () -> Kept? = remember { { seenAt[0]?.let { Kept(it, it) } } }
    val high = (ed.head?.playRes?.second ?: 288)
    val hold = { key[0] = Any() }
    fun set(f: AssStyle.() -> AssStyle) = put(now.f(), key[0])
    fun once(f: AssStyle.() -> AssStyle) { hold(); set(f) }
    LaunchedEffect(part) { if (part != StylePart.COLORS) picking = false }

    val head: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 12.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } else Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f).tapped("إعادة تسمية النمط", 14.dp) { onName() }.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(Words.apart(s.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Hint(says, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Icon(AppIcons.EditNote, null, Modifier.size(19.dp), tint = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            if (undoes) {
                GlassPlate {
                    PlateButton(AppIcons.Undo, "تراجع", ed.canUndo) { ed.undo() }
                    PlateButton(AppIcons.Redo, "إعادة", ed.canRedo) { ed.redo() }
                }
                Spacer(Modifier.width(8.dp))
            }
            val at = remember { arrayOfNulls<Rect>(1) }
            GlassPlate(Modifier.onGloballyPositioned { if (it.isAttached) at[0] = it.boundsInRoot() }) { PlateButton(Icons.Filled.MoreVert, "خيارات النمط") { onMenu(at[0]) } }
        }
    }
    val stage: @Composable (Modifier) -> Unit = { mod ->
        StyleStage(vm, s, words, still, mod, picking, onPick = { c -> hold(); set { colored(color, AssColor.withAlpha(c, AssColor.alpha(colorOf(color)))) }; vm.colorUsed(c); picking = false }, onHold = hold, onPlace = { seenAt[0] = it }) { set(it) }
    }
    val tabs: @Composable () -> Unit = { Segmented(parts.map { it to it.title }, part, small = true) { p -> asked = p; scope.launch { scroll.animateScrollTo((tops[p.ordinal] - 1).coerceAtLeast(0), Motion.soft()) } } }
    val fields: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (p in parts) PageCard(p.icon, p.title, Modifier.onPlaced { tops[p.ordinal] = it.positionInParent().y.roundToInt() }) {
                when (p) {
                    StylePart.FONT -> {
                        val at = remember { arrayOfNulls<Rect>(1) }
                        val painter: Painter = rememberVectorPainter(AppIcons.Font)
                        FontRow(s.font, vm.fonts, null, vm::attachFont, onPlace = { at[0] = it; if (fonts.motion.up) fonts.at = it }) { fonts.at = at[0]; fonts.face = IconFace(painter, 20.dp, starts = 22.dp); fontsOpen = true }
                        val names = rememberLabels(remember { listOf("عريض", "مائل", "تسطير", "يتوسطه خط") }, 12.sp, FontWeight.Medium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TagTool(AppIcons.Bold, "عريض", names, s.bold) { once { copy(bold = !bold) } }
                            TagTool(AppIcons.Italic, "مائل", names, s.italic) { once { copy(italic = !italic) } }
                            TagTool(AppIcons.Underline, "تسطير", names, s.underline) { once { copy(underline = !underline) } }
                            TagTool(AppIcons.Strikeout, "يتوسطه خط", names, s.strikeout) { once { copy(strikeout = !strikeout) } }
                        }
                        RulerRow("الحجم", null, s.size, 1.0, 0.0..10_000.0, hold, { set { copy(size = it) } }, rest = was.size)
                    }
                    StylePart.COLORS -> {
                        ColorTabs(AssWords.COLORS, (0..3).map { s.colorOf(it) }, color) { color = it }
                        val used = remember(ed.head, vm.usedColors) { (vm.usedColors + ed.styles.flatMap { listOf(it.primary, it.outline, it.shadow, it.secondary) }).distinct().take(24) }
                        ColorPicker(s.colorOf(color), used, onHold = hold, onColor = { c -> set { colored(color, c) } }, film = if (still == null || !vm.s.stylePreviewFilm) null else FromFilm(picking) { picking = !picking }, high = 150.dp)
                        LaunchedEffect(s.colorOf(color)) { if (s.colorOf(color) != was.colorOf(color)) { kotlinx.coroutines.delay(1_200); vm.colorUsed(s.colorOf(color)) } }
                    }
                    StylePart.PLACE -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            AlignGrid(s.alignment) { n -> once { at(n, high, was) } }
                            Column(Modifier.weight(1f)) {
                                Label(AssWords.ALIGN[s.alignment - 1], fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Hint("موضع السطر على الصورة، وتُقاس منه الهوامش")
                            }
                        }
                        val names = rememberLabels(remember { listOf("الهامش الأيسر", "الهامش الأيمن", "الهامش الرأسي") }, 13.sp, FontWeight.Medium)
                        val range = AssStyle.MARGINS.let { it.first.toDouble()..it.last.toDouble() }
                        Column {
                            RulerRow("الهامش الأيسر", names, s.marginL.toDouble(), 1.0, range, hold, { set { copy(marginL = it.toInt()) } }, rest = was.marginL.toDouble(), places = 0, wide = 104.dp)
                            RulerRow("الهامش الأيمن", names, s.marginR.toDouble(), 1.0, range, hold, { set { copy(marginR = it.toInt()) } }, rest = was.marginR.toDouble(), places = 0, wide = 104.dp)
                            RulerRow("الهامش الرأسي", names, s.marginV.toDouble(), 1.0, range, hold, { set { copy(marginV = it.toInt()) } }, rest = was.marginV.toDouble(), places = 0, wide = 104.dp)
                        }
                    }
                    StylePart.EDGE -> {
                        Label("نمط الحد", Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Segmented(StyleWords.BORDERS, s.border.takeIf { b -> StyleWords.BORDERS.any { it.first == b } } ?: AssStyle.OUTLINE, small = true) { b -> once { copy(border = b) } }
                        val names = rememberLabels(remember { listOf("الحد", "الظل") }, 13.sp, FontWeight.Medium)
                        Column {
                            RulerRow("الحد", names, s.outlineWidth, 0.1, 0.0..1000.0, hold, { set { copy(outlineWidth = it) } }, rest = was.outlineWidth)
                            RulerRow("الظل", names, s.shadowDepth, 0.1, 0.0..1000.0, hold, { set { copy(shadowDepth = it) } }, rest = was.shadowDepth)
                        }
                        ToolNote(when (s.border) {
                            AssStyle.BOX -> "خلف كل سطر صندوق بلون الحد، و«الحد» هو اتساعه حول النص."
                            AssStyle.SHADOW_BOX -> "خلف السطر كله صندوق واحد بلون الظل، و«الظل» هو اتساعه حول النص. تعرضه المشغلات المبنية على libass وحدها."
                            else -> null
                        })
                    }
                    StylePart.MORE -> {
                        val names = rememberLabels(remember { listOf("التحجيم الأفقي", "التحجيم الرأسي", "الدوران", "التباعد") }, 13.sp, FontWeight.Medium)
                        Column {
                            RulerRow("التحجيم الأفقي", names, s.scaleX, 1.0, 0.0..10_000.0, hold, { set { copy(scaleX = it) } }, rest = was.scaleX, unit = "%", wide = 108.dp)
                            RulerRow("التحجيم الرأسي", names, s.scaleY, 1.0, 0.0..10_000.0, hold, { set { copy(scaleY = it) } }, rest = was.scaleY, unit = "%", wide = 108.dp)
                            RulerRow("الدوران", names, s.angle, 1.0, -360.0..360.0, hold, { set { copy(angle = it) } }, rest = was.angle, unit = "°", major = 15, wide = 108.dp)
                            RulerRow("التباعد", names, s.spacing, 0.1, 0.0..1000.0, hold, { set { copy(spacing = it) } }, rest = was.spacing, places = 3, wide = 108.dp)
                        }
                        val at = remember { arrayOfNulls<Rect>(1) }
                        val painter: Painter = rememberVectorPainter(AppIcons.Encoding)
                        Box(Modifier.onGloballyPositioned { if (it.isAttached) { at[0] = it.boundsInRoot(); if (codes.motion.up) codes.at = at[0] } }) {
                            PanelRow(EditorTool(AppIcons.Encoding, "الترميز", value = Words.ltr("${s.encoding}") + StyleWords.encoding(s.encoding).let { if (it.isEmpty()) "" else " - $it" }, named = true, opens = ToolOpens.PANEL)) { codes.at = at[0]; codes.face = IconFace(painter, 20.dp, starts = 21.dp); codesOpen = true }
                        }
                    }
                    StylePart.PREVIEW -> PreviewPart(vm, words, still != null)
                }
            }
        }
    }

    // (another style on the page: from its beginning)
    LaunchedEffect(s.name) { if (asked == null) scroll.scrollTo(0) }
    Column(modifier) {
        head()
        if (chrome.wide && chrome.short) Row(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(bottom = 10.dp), contentAlignment = Alignment.TopCenter) { stage(Modifier.fillMaxSize()) }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                tabs()
                Spacer(Modifier.height(8.dp))
                Column(Modifier.weight(1f).fillMaxWidth().softTop(10.dp) { scroll.value / 40f }.verticalScroll(scroll).padding(bottom = 12.dp)) { fields() }
            }
        } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val most = maxHeight * 0.42f
            Column(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().padding(horizontal = 14.dp)) {
                stage(Modifier.fillMaxWidth().heightIn(max = most))
                Spacer(Modifier.height(10.dp))
                tabs()
                Column(Modifier.weight(1f).fillMaxWidth().softTop(10.dp) { scroll.value / 40f }.verticalScroll(scroll).padding(top = 10.dp, bottom = chrome.bottom + 12.dp)) { fields() }
            }
        }
    }

    // ------------------------------------------------------------------ out of their rows

    GlassPopup(fontsOpen, fonts, onDismiss = { fontsOpen = false }, look = remember { PopupLook(title = "اختيار الخط", dims = 0f, through = beside) { room -> 372.dp.coerceAtMost(room.width) } }) {
        ToolPage("اختيار الخط", { fontsOpen = false }, scrolls = false) { FontList(vm.fonts, s.font, ed.styles.map { it.font }, shown = fontsOpen, seen = { fonts.motion.up }, onAddFont) { n -> once { copy(font = n) } } }
    }
    GlassPopup(codesOpen, codes, onDismiss = { codesOpen = false }, look = remember { PopupLook(title = "الترميز", dims = 0f, through = beside) { room -> 348.dp.coerceAtMost(room.width) } }) {
        ToolPage("الترميز", { codesOpen = false }) {
            ToolNote("مجموعة حروف الخط، ولا تفيد إلا مع خطوط قديمة لا تتبع يونيكود. و«اتجاه النص تلقائي» يعرض السطر العربي وعلاماته بترتيبها الصحيح في المشغلات المبنية على libass، مثل mpv وVLC.")
            for (n in AssStyle.ENCODINGS) PanelChoice(StyleWords.encoding(n), null, n == s.encoding, sign = "$n") { once { copy(encoding = n) }; codesOpen = false }
        }
    }
}

/** A part of a page of the editor's: what it is, where that needs saying, and all that is in it. */
@Composable
internal fun PageCard(icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glassCard(RoundedCornerShape(22.dp), refract = false).padding(start = 12.dp, end = 12.dp, top = 11.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (icon != null && title != null) Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Label(title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

private fun AssStyle.colorOf(k: Int) = when (k) { 0 -> primary; 1 -> secondary; 2 -> outline; else -> shadow }
private fun AssStyle.colored(k: Int, c: Int) = when (k) { 0 -> copy(primary = c); 1 -> copy(secondary = c); 2 -> copy(outline = c); else -> copy(shadow = c) }

/** What a style is seen on: words of one's own, or a line of the file; the film's picture, or a colour. */
@Composable
private fun PreviewPart(vm: MainViewModel, words: String, hasFilm: Boolean) {
    val s = vm.s
    var text by remember { mutableStateOf(s.stylePreviewText) }
    OutlinedTextField(
        text, { text = it; s.stylePreviewText = it; vm.stylePreview++ }, label = { Text("نص المعاينة") }, placeholder = { Text(words, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        maxLines = 3, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(), supportingText = { Text("اتركه فارغًا لعرض سطر من الملف") },
        textStyle = fieldStyle()
    )
    if (hasFilm) Segmented(listOf(true to "صورة الفيديو", false to "لون"), s.stylePreviewFilm.also { vm.stylePreview }, small = true) { s.stylePreviewFilm = it; vm.stylePreview++ }
    if (!hasFilm || !s.stylePreviewFilm) {
        val c = s.stylePreviewColor.let { AssColor.of(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) }
        Label("لون خلفية المعاينة", Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        ColorPicker(c, listOf(0x7D99B0, 0x000000, 0xFFFFFF, 0x3A3F45, 0x9AA3AB).map { AssColor.of(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) }, onHold = {}, onColor = { k -> s.stylePreviewColor = AssColor.red(k) shl 16 or (AssColor.green(k) shl 8) or AssColor.blue(k); vm.stylePreview++ }, film = null, high = 110.dp)
    }
}

/** The style on the film's picture, or on a colour: drawn by libass, in the script's own measure. */
@Composable
private fun StyleStage(vm: MainViewModel, s: AssStyle, words: String, still: Bitmap?, modifier: Modifier, picking: Boolean, onPick: (Int) -> Unit, onHold: () -> Unit, /** Where it is, in the window. */ onPlace: (Rect) -> Unit, onSet: (AssStyle.() -> AssStyle) -> Unit) {
    val ed = vm.editor
    val view = LocalView.current
    val head = ed.head ?: AssHead.fresh("", 0, 0, s)
    val (rx, ry) = head.playRes
    val shape = ed.film?.let { it.first.toFloat() / it.second } ?: (rx.toFloat() / ry)
    vm.stylePreview
    val onFilm = still != null && vm.s.stylePreviewFilm
    val ground = Color(vm.s.stylePreviewColor or (0xFF shl 24))
    val picture = remember(still) { still?.asImageBitmap() }
    val screen = rememberAssScreen(vm.fonts)
    val now by rememberUpdatedState(s)
    val held by rememberUpdatedState(onHold); val act by rememberUpdatedState(onSet)
    if (screen != null) {
        SideEffect { ed.film?.let { screen.film(it.first, it.second) } }
        LaunchedEffect(screen, head, s, words, ed.after) {
            if (s.size * maxOf(s.scaleX, s.scaleY) / 100 <= 3.2 * ry) screen.script(ed.after) { SubFormats.toText(SubDoc(SubFormat.ASSA, head.withStyles(listOf(s)).toString(), null, listOf(SubEntry(0, 10_000, words, CueInfo(extra = s.name)))), "") }
        }
    }
    // the margins are seen while they, or the side they are measured from, are being set
    var measures by remember { mutableStateOf(false) }
    val places = listOf(s.marginL, s.marginR, s.marginV, s.alignment)
    val first = remember { arrayOf<Any>(s.name to places) }
    LaunchedEffect(places, s.name) {
        val was = first[0]; first[0] = s.name to places
        // (another style is another's margins: nothing was set)
        if (was == first[0] || (was as Pair<*, *>).first != s.name) { measures = false; return@LaunchedEffect }
        measures = true; kotlinx.coroutines.delay(1_300); measures = false
    }
    val guide by androidx.compose.animation.core.animateFloatAsState(if (measures) 1f else 0f, Motion.quick(), label = "margins")
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val k = shape.coerceIn(0.4f, 4f)
        val w = if (maxHeight.value.isFinite() && maxWidth / k > maxHeight) maxHeight * k else maxWidth
        Box(
            Modifier.size(w, w / k).onGloballyPositioned { if (it.isAttached) onPlace(it.boundsInRoot()) }.clip(RoundedCornerShape(18.dp)).semantics { contentDescription = "معاينة النمط" }
                .drawBehind {
                    if (onFilm && picture != null) drawImage(picture, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
                    else drawRect(ground)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val size0 = now.size; val margin0 = now.marginV; val up = now.alignment <= 3; val middle = now.alignment in 4..6
                        var zoom = 1f; var pan = 0f; var began = false; var last = Double.NaN
                        while (true) {
                            val e = awaitPointerEvent()
                            val n = e.changes.count { it.pressed }
                            if (n == 0) break
                            if (n >= 2) zoom *= e.calculateZoom() else pan += e.calculatePan().y
                            if (!began) {
                                if (abs(zoom - 1f) < 0.03f && abs(pan) < viewConfiguration.touchSlop) continue
                                began = true; pan = 0f; zoom = 1f; held(); view.feel(false)
                            }
                            e.changes.forEach { it.consume() }
                            val to = (size0 * zoom).let { if (it >= 20) Math.round(it).toDouble() else Math.round(it * 2) / 2.0 }.coerceIn(1.0, 2_000.0)
                            val by = (pan / size.height * ry).roundToInt()
                            val margin = if (middle) margin0 else (margin0 + if (up) -by else by).coerceIn(0, ry)
                            if (to != last || margin != now.marginV) { last = to; act { copy(size = to, marginV = margin) } }
                        }
                    }
                }
        ) {
            if (screen != null) AssLines(screen, Modifier.fillMaxSize()) { 1_000L }
            Box(Modifier.fillMaxSize().drawBehind { if (guide > 0.01f) margins(now, rx, ry, guide) })
            if (picking && onFilm) PickOnPicture(Modifier.fillMaxSize(), { still }, onPick)
        }
    }
}

/** The margins of [s] on the picture, in a script of [rx] by [ry]: from the left and the right, and from the top or the bottom, whichever its lines are measured from. */
private fun DrawScope.margins(s: AssStyle, rx: Int, ry: Int, alpha: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    fun line(a: Offset, b: Offset) { drawLine(Color.Black.copy(alpha = 0.45f * alpha), a, b, 2.6.dp.toPx(), pathEffect = dash); drawLine(Color.White.copy(alpha = 0.95f * alpha), a, b, 1.2.dp.toPx(), pathEffect = dash) }
    for (x in floatArrayOf(s.marginL * size.width / rx, size.width - s.marginR * size.width / rx)) if (x in 0f..size.width) line(Offset(x, 0f), Offset(x, size.height))
    val y = when (s.alignment) { in 1..3 -> size.height - s.marginV * size.height / ry; in 7..9 -> s.marginV * size.height / ry; else -> return }
    if (y in 0f..size.height) line(Offset(0f, y), Offset(size.width, y))
}
