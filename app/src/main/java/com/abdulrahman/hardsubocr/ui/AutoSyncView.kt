package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AutoSync
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Bad
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 3.0.54: the automatic synchronization, the first tab of «مزامنة التوقيت»: what the subtitle is put in step with, what was
 * found — how sure it is, the speed, how far each part of the subtitle moved — and the lines beside their partners, before
 * anything is changed. One column on a phone; on a wide screen the lines have a side of their own.
 */
@Composable
internal fun AutoSyncPane(vm: MainViewModel, room: HeadRoom, modifier: Modifier = Modifier) {
    val m = vm.autoSync
    val chrome = LocalChrome.current
    LaunchedEffect(vm.editor.document) { m.shownOn(vm.editor.document) }
    var only by rememberSaveable { mutableStateOf(false) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) m.useFile(it) }
    val pickFilm = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) m.pickFilm(it) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val r = m.result
    // the first of the lines listed that is of a part
    val rows = remember(r, m.order, only) { if (r == null) emptyList() else m.order.withIndex().filter { !only || r.partner[it.value] < 0 }.map { it.index } }
    val lead = if (chrome.twoPane) 1 else 3
    val showPart: (AutoSync.Part) -> Unit = { p ->
        val at = rows.indexOfFirst { it >= p.from }
        if (at >= 0) scope.launch { list.animateScrollToItem(at + lead) }
    }

    val reference: @Composable (Modifier) -> Unit = { mod ->
        ReferenceCard(m, mod, onFile = { pickFile.launch(SUBTITLE_TYPES) }, onFilm = { pickFilm.launch(arrayOf("video/*")) })
    }
    val outcome: @Composable (Modifier) -> Unit = { mod -> Outcome(m, mod, onPart = showPart) }
    val lines: LazyListScope.() -> Unit = {
        if (r != null && r.trust != AutoSync.Trust.NOTHING) {
            item(key = "linesHead") { LinesHead(m, r, only, chrome.twoPane) { only = it } }
            items(rows, key = { "l$it" }) { k -> MatchedLine(m, r, m.order[k], chrome.twoPane && !chrome.short, Modifier.padding(horizontal = 16.dp, vertical = if (chrome.twoPane) 3.dp else 4.dp)) }
            if (rows.isEmpty()) item(key = "noLines") { CenterNote("لكل سطر نظير في المرجع.") }
        }
    }

    val padding = remember(room, chrome) { room.over(top = 4.dp, bottom = chrome.bottom + 8.dp) }
    if (chrome.twoPane) {
        Row(modifier.fillMaxSize()) {
            val first = rememberLazyListState()
            LazyColumn(Modifier.weight(0.46f).fillMaxHeight().underHead(room) { first.gone() }, first, contentPadding = padding) {
                item(key = "reference") { reference(cardPad) }
                item(key = "outcome") { outcome(cardPad) }
            }
            LazyColumn(Modifier.weight(0.54f).fillMaxHeight().underHead(room) { list.gone() }, state = list, contentPadding = padding) {
                lines()
                if (r == null || r.trust == AutoSync.Trust.NOTHING) item(key = "how") { HowItWorks(cardPad) }
            }
        }
    } else Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().underHead(room) { list.gone() }, state = list, contentPadding = padding) {
            item(key = "reference") { reference(cardPad) }
            item(key = "outcome") { outcome(cardPad) }
            lines()
            if (r == null && !m.running && m.error == null) item(key = "how") { HowItWorks(cardPad) }
        }
    }
}

// ============================================================================ the reference

@Composable
private fun ReferenceCard(m: AutoSyncModel, modifier: Modifier, onFile: () -> Unit, onFilm: () -> Unit) {
    // on a phone on its side its height goes to what was found
    if (LocalChrome.current.short) Column(modifier.fillMaxWidth().glassCard().padding(12.dp)) {
        Segmented(listOf(SyncBy.FILE to "ملف ترجمة", SyncBy.TRACK to "ترجمة الفيديو", SyncBy.SOUND to "صوت الفيديو"), m.by) { m.choose(it) }
        Spacer(Modifier.height(8.dp))
        ReferenceChoice(m, onFile, onFilm)
    } else SectionCard("المرجع", "", modifier, subtitle = "ما تُضبط عليه أسطر الملف المفتوح", icon = AppIcons.Sync) {
        LiquidTiles(
            listOf(
                TileSpec("", "ملف ترجمة", "بأي لغة", icon = AppIcons.Subtitles),
                TileSpec("", "ترجمة الفيديو", "المضمّنة فيه", icon = AppIcons.FilmSubtitle),
                TileSpec("", "صوت الفيديو", "مواضع الكلام", icon = AppIcons.Sound)
            ),
            m.by.ordinal, enabled = true, columns = 3
        ) { m.choose(SyncBy.entries[it]) }
        Spacer(Modifier.height(12.dp))
        ReferenceChoice(m, onFile, onFilm)
    }
}

/** The file, or the film and which of its streams. */
@Composable
private fun ReferenceChoice(m: AutoSyncModel, onFile: () -> Unit, onFilm: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (m.by == SyncBy.FILE) {
            val name = m.referenceName
            if (name == null) LiquidButton(onClick = onFile, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.FileOpen, null, Modifier.size(20.dp)); Label("اختيار الملف المرجعي")
            } else Chosen(AppIcons.Subtitles, Words.file(name), Words.lines(m.reference.size), "تغيير", onFile)
        } else {
            val film = m.film
            if (film == null) LiquidButton(onClick = onFilm, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Movie, null, Modifier.size(20.dp)); Label("اختيار الفيديو")
            } else {
                Chosen(AppIcons.Movie, Words.file(film.second.ifEmpty { "فيديو" }), if (m.stage == AutoSyncModel.Stage.OPEN) "فتح الملف…" else null, "تغيير", onFilm)
                val offered = m.offered
                AnimatedVisibility(offered.size > 1, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hint(if (m.by == SyncBy.SOUND) "مسارات الصوت" else "الترجمات المضمّنة: اختر الأقرب إلى حوار ملفك", Modifier.padding(horizontal = 4.dp))
                        offered.forEach { t -> TrackRow(m.trackName(t), m.trackNote(t), t.index == m.track) { m.useTrack(t.index) } }
                    }
                }
            }
        }
    }
}

/** What was chosen, and the way to change it. */
@Composable
private fun Chosen(icon: ImageVector, name: String, note: String?, action: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHighest.copy(alpha = 0.7f)).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = scheme.primary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) Hint(note, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        LiquidButton(onClick = onClick, material = GlassMaterial.Clear, minHeight = 38.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Label(action) }
    }
}

@Composable
private fun TrackRow(name: String, note: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val edge by animateColorAsState(if (on) scheme.primary else Color.Transparent, Motion.quick(), label = "track")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHighest.copy(alpha = if (on) 0.85f else 0.5f))
            .border(1.5.dp, edge, RoundedCornerShape(14.dp)).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Hint(note, maxLines = 1)
        }
        if (on) Icon(Icons.Filled.CheckCircle, null, Modifier.size(20.dp), tint = scheme.primary)
    }
}

// ============================================================================ what was found

@Composable
private fun Outcome(m: AutoSyncModel, modifier: Modifier, onPart: (AutoSync.Part) -> Unit) {
    val r = m.result
    val stage = m.stage
    // matching two files takes a few hundredths of a second: its progress is shown only when there is something to wait for
    val waiting by androidx.compose.runtime.produceState(false, stage != null) {
        value = false
        if (stage != null) { kotlinx.coroutines.delay(260); value = true }
    }
    AnimatedContent(
        when { stage != null && stage != AutoSyncModel.Stage.OPEN -> if (waiting) 1 else 0; m.error != null -> 2; r != null -> 3; else -> 0 },
        transitionSpec = { Motion.fadeThrough() }, label = "outcome"
    ) { what ->
        when (what) {
            1 -> Working(m, modifier)
            2 -> Told(Icons.Filled.Warning, Amber.ink, "تعذرت المزامنة", m.error ?: "", modifier)
            3 -> if (r != null) {
                if (r.trust == AutoSync.Trust.NOTHING) Told(
                    Icons.Filled.Close, Bad.ink, "لا يوجد تطابق",
                    (if (r.bySound) "لا توافق أسطر الملف كلام هذا الفيديو." else "لا يظهر أن الملفين للعمل نفسه.") + " لم يتغير شيء في ملفك. إن كان المرجع صحيحًا فاضبط التوقيت من تبويب «النقاط».", modifier
                ) else FoundCard(m, r, modifier, onPart)
            }
            else -> Spacer(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Working(m: AutoSyncModel, modifier: Modifier) {
    val stage = m.stage ?: AutoSyncModel.Stage.MATCH
    Column(modifier.fillMaxWidth().glassCard().padding(16.dp)) {
        ProgressLine(stage.title, String.format(Locale.US, "%d%%", (m.part * 100).toInt()), m.part, MaterialTheme.colorScheme.primary)
        if (stage == AutoSyncModel.Stage.LISTEN) Hint("يُحلَّل الصوت على الجهاز نفسه، ويُحفظ الناتج حتى تغلق الملف.", Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
        LiquidButton(onClick = { m.stop() }, material = GlassMaterial.Clear, minHeight = 38.dp, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) { Label("إيقاف") }
    }
}

@Composable
private fun Told(icon: ImageVector, color: Color, title: String, text: String, modifier: Modifier) {
    Row(modifier.fillMaxWidth().glassCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Mark(icon, color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(swashTitle(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Hint(text, Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun Mark(icon: ImageVector, color: Color) {
    Box(Modifier.size(44.dp).background(color.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = color) }
}

@Composable
private fun FoundCard(m: AutoSyncModel, r: AutoSync.Result, modifier: Modifier, onPart: (AutoSync.Part) -> Unit) {
    val sure = r.trust == AutoSync.Trust.SURE
    val color = (if (sure) Good else Amber).ink
    var part by remember(r) { mutableIntStateOf(-1) }
    Column(modifier.fillMaxWidth().glassCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mark(if (sure) Icons.Filled.CheckCircle else Icons.Filled.Warning, color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(swashTitle(if (sure) "تطابق مؤكد" else "تطابق يحتاج مراجعة"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Hint(
                    if (r.bySound) "سُمع كلام عند ${Words.num(r.found)} من ${Words.lines(r.counted)}"
                    else "وُجد نظير لـ ${Words.num(r.found)} من ${Words.lines(r.counted)}",
                    Modifier.padding(top = 2.dp)
                )
            }
            Text(Words.ltr("${AutoSync.share(r)}%"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
        }
        if (!sure) Hint("راجع الأسطر أدناه قبل التطبيق، خصوصًا ما لا نظير له.")

        // the speed, how it moves, what stands alone
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fact("السرعة", speed(r.rate), Modifier.weight(1f))
            if (r.parts.size == 1 && !r.bent) Fact("الإزاحة", Words.moved(r.parts[0].shiftMs), Modifier.weight(1f))
            else Fact("الإزاحة", if (r.bent) "متغيرة" else Words.parts(r.parts.size), Modifier.weight(1f))
            Fact(if (r.bySound) "بلا كلام" else "بلا نظير", if (r.alone == 0) "لا شيء" else Words.lines(r.alone), Modifier.weight(1f))
        }
        when (m.now) {
            AutoSyncModel.Now.READY -> LiquidButton(onClick = { m.apply() }, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Done, null, Modifier.size(20.dp)); Label("تطبيق المزامنة")
            }
            AutoSyncModel.Now.APPLIED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, Modifier.size(20.dp), tint = Good.ink)
                Spacer(Modifier.width(8.dp))
                Label("طُبّقت على الملف المفتوح، وبقي حفظه", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                LiquidButton(onClick = { m.undo() }, material = GlassMaterial.Clear, minHeight = 38.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    Icon(AppIcons.Undo, null, Modifier.size(18.dp)); Label("تراجع")
                }
            }
            AutoSyncModel.Now.CHANGED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Hint("تغيّرت أسطر الملف بعد هذه المطابقة.", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LiquidButton(onClick = { m.again() }, material = GlassMaterial.Tinted, minHeight = 38.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Label("مطابقة من جديد") }
            }
        }
        if (!r.bySound) SwitchRow(
            "مطابقة حدود الأسطر", "يبدأ السطر وينتهي مع نظيره في المرجع. عند الإيقاف تتحرك الأسطر وتبقى مددها كما هي.",
            m.onPartner
        ) { m.edges(it) }
        if (r.parts.size > 1 || r.bent) {
            PartsMap(m, r, part) { part = it; onPart(r.parts[it]) }
            if (!r.bent) PartsList(m, r, part) { part = it; onPart(r.parts[it]) }
            else Hint("لا تثبت إزاحة واحدة في هذا الملف، فيتحرك كل سطر بإزاحة الأسطر المجاورة له.")
        }
    }
}

/** «25 ← 23.976» for a change of frame rate, a percentage for any other speed. */
private fun speed(rate: Double): String {
    if (AutoSync.sameSpeed(rate)) return "مطابقة"
    fun n(v: Double) = if (v == Math.rint(v)) v.toInt().toString() else String.format(Locale.US, "%.3f", v).trimEnd('0')
    return AutoSync.frameRates(rate)?.let { (a, b) -> "${Words.ltr(n(a))} ← ${Words.ltr(n(b))}" } ?: Words.ltr(String.format(Locale.US, "%.2f%%", AutoSync.percent(rate)))
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.background(scheme.surfaceContainerHighest.copy(alpha = 0.7f), RoundedCornerShape(14.dp)).padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Label(value, color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold, align = androidx.compose.ui.text.style.TextAlign.Center, tail = false)
        Label(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, align = androidx.compose.ui.text.style.TextAlign.Center, tail = false)
    }
}

/** How well a part is known: by how many of its lines found their own. */
private fun weak(p: AutoSync.Part): Boolean { val n = p.counted - p.lacking; return n <= 0 || p.found * 2 < n }

/**
 * The subtitle along the film, from its beginning at the left as a player shows it: each part a bar over the time it covers,
 * the higher the later it was moved. A part that few of its lines speak for is amber.
 */
@Composable
private fun PartsMap(m: AutoSyncModel, r: AutoSync.Result, chosen: Int, onPart: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val times = remember(r) { m.order.map { r.start(it) } }
    if (times.isEmpty()) return
    val from = 0L
    val to = remember(r) { m.order.maxOf { r.end(it) }.coerceAtLeast(1L) }
    // the shifts along the subtitle: a step for each part, or every line's own where no offset holds
    val steps = remember(r) { r.parts.map { it.shiftMs } }
    val bend = remember(r) { if (!r.bent) emptyList() else m.order.map { r.start(it) - (m.base[it].startMs * r.rate).toLong() } }
    val least = remember(r) { (if (r.bent) bend else steps).min() }
    val most = remember(r) { (if (r.bent) bend else steps).max() }
    val lineColor = scheme.primary
    Column(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHighest.copy(alpha = 0.55f))
                    .pointerInput(r) {
                        detectTapGestures { o ->
                            val at = from + ((o.x / size.width).coerceIn(0f, 1f) * (to - from)).toLong()
                            val k = r.parts.indexOfLast { p -> times.getOrElse(p.from) { 0L } <= at }
                            onPart(k.coerceAtLeast(0))
                        }
                    }
            ) {
                val pad = 12.dp.toPx()
                val thick = 10.dp.toPx()
                fun x(t: Long) = (t - from).toFloat() / (to - from) * size.width
                fun y(shift: Long): Float {
                    val span = (most - least).toFloat()
                    val k = if (span <= 0f) 0.5f else (shift - least) / span
                    return size.height - pad - thick / 2 - k * (size.height - 2 * pad - thick)
                }
                for (q in 1..3) drawLine(scheme.outlineVariant.copy(alpha = 0.35f), Offset(size.width * q / 4, 0f), Offset(size.width * q / 4, size.height), 1f)
                if (r.bent) {
                    val path = Path()
                    val every = (times.size / 240).coerceAtLeast(1)
                    for (k in times.indices step every) { val p = Offset(x(times[k]), y(bend[k])); if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                    drawPath(path, lineColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else r.parts.forEachIndexed { k, p ->
                    val a = x(times.getOrElse(p.from) { from })
                    val b = maxOf(x(if (p.to < times.size) times[p.to] else to) - 2.dp.toPx(), a + 4.dp.toPx())
                    val c = if (weak(p)) Amber else lineColor
                    val h = y(p.shiftMs)
                    if (k > 0) drawLine(scheme.outline.copy(alpha = 0.6f), Offset(a - 1.dp.toPx(), y(r.parts[k - 1].shiftMs)), Offset(a - 1.dp.toPx(), h), 1.5.dp.toPx())
                    drawRoundRect(c.copy(alpha = if (chosen < 0 || chosen == k) 1f else 0.38f), Offset(a, h - thick / 2), Size(b - a, thick), CornerRadius(thick / 2))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp)) {
                Text(Words.clock(from), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(Words.clock((from + to) / 2), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(Words.clock(to), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PartsList(m: AutoSyncModel, r: AutoSync.Result, chosen: Int, onPart: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var all by remember(r) { mutableStateOf(false) }
    val shown = if (all || r.parts.size <= 5) r.parts else r.parts.take(4)
    Column(Modifier.fillMaxWidth()) {
        shown.forEachIndexed { k, p ->
            val a = m.order.getOrNull(p.from)?.let { r.start(it) } ?: 0L
            val b = m.order.getOrNull(p.to - 1)?.let { r.end(it) } ?: a
            Row(
                Modifier.fillMaxWidth().bleed(6.dp).clip(RoundedCornerShape(12.dp)).background(if (chosen == k) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onPart(k) }.heightIn(min = 44.dp).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(24.dp).background((if (weak(p)) Amber else scheme.primary).copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                    Label("${k + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (weak(p)) Amber.ink else scheme.primary)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Words.ltr("${Words.clock(a)} – ${Words.clock(b)}"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Hint(
                        when {
                            p.counted > 0 && p.lacking == p.counted -> "${Words.lines(p.to - p.from)} • لا شيء عندها في المرجع"
                            weak(p) -> "${Words.lines(p.to - p.from)} • القليل منها ${if (r.bySound) "عنده كلام" else "له نظير"}"
                            else -> Words.lines(p.to - p.from)
                        }, maxLines = 1
                    )
                }
                Text(Words.moved(p.shiftMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (weak(p)) Amber.ink else scheme.primary)
            }
        }
        if (r.parts.size > 5) Text(
            if (all) "عرض أقل" else "عرض كل الأجزاء (${r.parts.size})",
            style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).clickable { all = !all }.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

// ============================================================================ the lines beside their partners

@Composable
private fun LinesHead(m: AutoSyncModel, r: AutoSync.Result, only: Boolean, wide: Boolean, onOnly: (Boolean) -> Unit) {
    val title: @Composable (Modifier) -> Unit = { mod ->
        Label(if (r.bySound) "معاينة الأسطر" else "الأسطر ونظائرها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = mod)
    }
    val filter: @Composable (Modifier) -> Unit = { mod ->
        Segmented(listOf(false to "الكل ${m.order.size}", true to (if (r.bySound) "بلا كلام ${r.alone}" else "بلا نظير ${r.alone}")), only, modifier = mod) { onOnly(it) }
    }
    if (wide) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        title(Modifier.weight(0.42f).padding(horizontal = 4.dp))
        filter(Modifier.weight(0.58f))
    } else Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp)) {
        title(Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
        filter(Modifier)
    }
}

/** A line with its new time and the one it had, and its partner under it; [beside] it where there is room for both. */
@Composable
private fun MatchedLine(m: AutoSyncModel, r: AutoSync.Result, i: Int, beside: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val e = m.base.getOrNull(i) ?: return
    val after = m.preview.getOrNull(i) ?: return
    val with = r.partner[i]
    val partner: SubEntry? = if (r.bySound || with < 0) null else m.reference.getOrNull(with)
    val other: @Composable (Modifier, androidx.compose.ui.text.style.TextAlign) -> Unit = { mod, align ->
        Text(
            plainLine(partner?.text ?: "").ifBlank { "سطر من صور، يُعرف بتوقيته فقط" },
            style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
            textAlign = align, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = mod
        )
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainer.copy(alpha = 0.72f)).padding(horizontal = 12.dp, vertical = if (beside) 8.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${i + 1}", color = scheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 1.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(Words.ltr(Timestamps.srt(after.startMs)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (after.startMs < 0) Amber.ink else scheme.onSurface, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            if (after.startMs != e.startMs) Text(Words.ltr(Timestamps.srt(e.startMs)), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.75f), maxLines = 1, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
            Spacer(Modifier.weight(1f))
            if (with < 0) Text(
                if (r.bySound) "بلا كلام" else "بلا نظير", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Amber.ink,
                modifier = Modifier.background(Amber.copy(alpha = 0.15f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Row(verticalAlignment = Alignment.Top) {
            Text(plainLine(e.text), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (beside && partner != null) { Spacer(Modifier.width(14.dp)); other(Modifier.weight(1f), androidx.compose.ui.text.style.TextAlign.Left) }
        }
        if (!beside && partner != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(18.dp).background(scheme.primary.copy(alpha = 0.55f), RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(8.dp))
            other(Modifier.weight(1f), androidx.compose.ui.text.style.TextAlign.Right)
        }
    }
}

private val TAGS = Regex("<[^>]{1,60}>|\\{\\\\[^}]*\\}")

/** A line in one piece without its marks: only to be read here. */
private fun plainLine(t: String): String = CueTextEdit.toEditable(t).replace(TAGS, "").replace(Regex("\\s*\\n\\s*"), " ").trim()

@Composable
private fun HowItWorks(modifier: Modifier) {
    SectionCard("كيف تعمل", "", modifier, icon = AppIcons.Eye) {
        PointLine("ملف ترجمة", "ترجمة مضبوطة للعمل نفسه بأي لغة. تُقارَن الأسطر بتوقيتها ومدتها وطولها وعلامات الاستفهام والأرقام والأسماء المشتركة.")
        PointLine("ترجمة الفيديو", "الترجمة المضمّنة في ملف الفيديو، نصية كانت أو صورًا.")
        PointLine("صوت الفيديو", "تُحدَّد مواضع الكلام في الصوت، ثم تُضبط الأسطر عليها. استخدمه عند عدم وجود ترجمة مضبوطة، فالمزامنة مع ملف أدق.")
        PointLine("النتيجة قبل التطبيق", "تُعالَج فروق السرعة والمشاهد المحذوفة والفواصل، وتظهر النتيجة لمراجعتها. لا يتغير الملف حتى تضغط «تطبيق المزامنة».")
    }
}
