package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.LogText
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.job.LogLine
import com.abdulrahman.hardsubocr.job.Progress
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Bad
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.ink
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun n(v: Int) = String.format(Locale.US, "%,d", v)

private fun frames(k: Int) = Words.count(k, "إطار", "إطاران", "إطارات", "إطارًا", "إطار")

/** A small fact with its mark: the speed, the time left. */
@Composable
internal fun MarkedLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(7.dp))
        Hint(text, maxLines = 2)
    }
}

/** [tight]: the same in less room: a smaller ring, what came of the pictures on one line. */
@Composable
fun ProgressCard(p: Progress, modifier: Modifier = Modifier, tight: Boolean = false) {
    val phase = LogText.phase(p.phase)
    Column(modifier.fillMaxWidth().glassCard().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(p.fraction, "الإجمالي", size = if (tight) 98.dp else 118.dp)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(phase.work.ifEmpty { "تجهيز المهمة" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, lines = 2)
                if (phase.by.isNotEmpty()) Label(Words.ltr(phase.by), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, tail = false)
                Text(
                    when {
                        p.stage == 1 -> Words.pictures(p.subtitlesFound) + " حتى الآن"
                        p.total > 0 -> "${n(p.done)} من ${Words.pictures(p.total)}"
                        else -> Words.pictures(p.done)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                val scans = p.speed <= 0 && p.framesPerSec > 0 && (p.decodeFraction ?: 1f) < 1f
                if (p.speed > 0) MarkedLine(AppIcons.Bolt, String.format(Locale.US, "%.1f صورة في الثانية", p.speed))
                else if (scans) MarkedLine(AppIcons.Bolt, frames(p.framesPerSec.roundToInt()) + " في الثانية")
                MarkedLine(AppIcons.Clock, (if (p.etaSec.isNaN()) "" else (if (p.stage == 1) "بقي للصور " else "بقي ").plus(Timestamps.human(p.etaSec)).replace(' ', '\u00A0') + " • ") + ("مضى " + Timestamps.human(p.elapsedSec)).replace(' ', '\u00A0'))
            }
        }
        p.decodeFraction?.let { d ->
            Spacer(Modifier.height(10.dp))
            ProgressLine(
                if (p.stage > 0) "1 · استخراج الصور" else "تحليل الفيديو",
                // done, how fast it went no longer says anything
                if (d >= 1f && p.frames > 0) "اكتمل • ${n(p.frames)} إطار"
                else String.format(Locale.US, "%.1f%%", d.coerceIn(0f, 1f) * 100) +
                    (if (p.frames > 0) " • ${n(p.frames)} إطار" else "") +
                    (if (p.framesPerSec > 0 && p.speed > 0) String.format(Locale.US, " • %.0f في الثانية", p.framesPerSec) else ""),
                d, Amber
            )
            ProgressLine(
                if (p.stage > 0) "2 · قراءة النصوص" else "قراءة النصوص",
                if (p.stage == 1) "تبدأ بعد اكتمال الصور"
                else "${n(p.done)} من ${n(maxOf(p.total, p.subtitlesFound))}",
                if (p.stage == 1 || p.total <= 0) 0f else p.done.toFloat() / p.total,
                MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(if (tight) 10.dp else 12.dp))
        val none = MaterialTheme.colorScheme.onSurface
        if (tight) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatWord("ناجحة", n(p.ok), Good.ink); StatWord("فارغة", n(p.empty), Amber.ink); StatWord("فاشلة", n(p.failed), if (p.failed > 0) Bad.ink else none)
        } else RowSpaced {
            StatTile("ناجحة", n(p.ok), Good.ink, Modifier.weight(1f))
            StatTile("فارغة", n(p.empty), Amber.ink, Modifier.weight(1f))
            StatTile("فاشلة", n(p.failed), if (p.failed > 0) Bad.ink else none, Modifier.weight(1f))
        }
        if (p.cached > 0 || p.retries > 0) {
            Spacer(Modifier.height(6.dp))
            Hint(listOfNotNull(if (p.cached > 0) "من ذاكرة الاستئناف: ${n(p.cached)}" else null, if (p.retries > 0) "إعادات المحاولة: ${n(p.retries)}" else null).joinToString("  •  "))
        }
    }
}

/** [StatTile] on a line with others. */
@Composable
private fun StatWord(label: String, value: String, color: androidx.compose.ui.graphics.Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(value, color = color, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
    Spacer(Modifier.width(5.dp))
    Hint(label)
}

enum class LogFilter { ALL, PROBLEMS, TEXT }

private val LOG_FILTERS = listOf(LogFilter.ALL to "الكل", LogFilter.TEXT to "النصوص", LogFilter.PROBLEMS to "المشاكل")

private fun LogFilter.keep(line: String): Boolean = when (this) {
    LogFilter.ALL -> true
    LogFilter.PROBLEMS -> line.startsWith("✖") || line.startsWith("↻") || line.contains("⚠")
    LogFilter.TEXT -> line.startsWith("✓") || line.startsWith("♻")
}

private fun List<LogLine>.keptBy(f: LogFilter) = if (f == LogFilter.ALL) this else filter { f.keep(it.text) }

/** One line of the log: its mark, when in the film, and what it says (3.0.54: LogText.kt). */
@Composable
private fun LogLineRow(line: LogLine, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val r = remember(line.id, line.text) { LogText.of(line.text) }
    val (icon, tint) = when (r.kind) {
        LogText.Kind.READ -> AppIcons.Done to Good
        LogText.Kind.KEPT -> AppIcons.Storage to scheme.primary
        LogText.Kind.EMPTY -> AppIcons.Nothing to scheme.onSurfaceVariant
        LogText.Kind.AGAIN -> AppIcons.Sync to Amber
        LogText.Kind.FAILED -> Icons.Filled.Close to Bad
        LogText.Kind.PICTURE -> AppIcons.Image to scheme.primary
        LogText.Kind.WARN -> Icons.Filled.Warning to Amber
        LogText.Kind.NOTE -> AppIcons.Info to scheme.onSurfaceVariant
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)) {
        Icon(icon, null, Modifier.padding(top = 1.dp).size(16.dp), tint = tint.ink)
        Spacer(Modifier.width(10.dp))
        if (r.at != null) {
            Text(
                Words.clock(r.at, tenths = true), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 1.dp).widthIn(min = 58.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            (r.name?.let { Words.apart(it) + ": " } ?: "") + r.text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = when (r.kind) { LogText.Kind.FAILED -> Bad.ink; LogText.Kind.READ, LogText.Kind.KEPT -> scheme.onSurface; else -> scheme.onSurfaceVariant },
            modifier = Modifier.weight(1f)
        )
    }
}

/** «3 أسطر جديدة». */
private fun freshLines(n: Int) = Words.count(n, "سطر جديد", "سطران جديدان", "أسطر جديدة", "سطرًا جديدًا", "سطر جديد")

/** The panel's title, all that is left of it folded. */
private val LOG_HEAD = 64.dp

/**
 * 3.0.56: the job's log in a card of its own. The card is as tall as the room it is given, however many lines come, and its lines
 * move inside it under a finger. (On a phone held upright they were the page's own: a page of four hundred lines, that grew as
 * one looked at it.) New lines come in at the top; scrolled down to read, it stays where it is, and says how many have come since
 * in a button that leads back to them.
 *
 * [onToggle]: where it folds up to its title, which then says the line written last. [page]: what it stands in; where that is
 * taller than the screen, a finger on the lines first brings the whole panel into view.
 */
@Composable
internal fun LogPanel(
    log: () -> List<LogLine>,
    filter: LogFilter,
    onFilter: (LogFilter) -> Unit,
    modifier: Modifier = Modifier,
    open: Boolean = true,
    onToggle: (() -> Unit)? = null,
    page: androidx.compose.foundation.ScrollState? = null
) {
    val fold = animateFloatAsState(if (open) 1f else 0f, Motion.soft(), label = "logFold")
    Column(
        modifier
            .glassCard()
            .layout { m, c ->
                // laid out as tall as it stands open, however much of it is out: its lines are not laid out anew on the way
                val head = LOG_HEAD.roundToPx()
                val whole = if (c.hasBoundedHeight) maxOf(c.maxHeight, head) else head
                val p = m.measure(c.copy(minHeight = whole, maxHeight = whole))
                layout(p.width, (head + (whole - head) * fold.value).roundToInt()) { p.place(0, 0) }
            }
    ) {
        val lines = log()
        val shown = remember(lines, filter) { lines.keptBy(filter) }
        LogTitle(lines, if (open) null else lines.firstOrNull(), shown.size, open, { fold.value }, onToggle)
        Column(Modifier.weight(1f).graphicsLayer { alpha = ((fold.value - 0.15f) / 0.6f).coerceIn(0f, 1f) }.then(HiddenElement(!open))) {
            Segmented(LOG_FILTERS, filter, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) { onFilter(it) }
            LogLines(shown, filter, page, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** Its mark, its name with how many lines there are (folded: the last of them), the way to copy it, and which way it folds. */
@Composable
private fun LogTitle(lines: List<LogLine>, last: LogLine?, shown: Int, open: Boolean, fold: () -> Float, onToggle: (() -> Unit)?) {
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme
    val all by rememberUpdatedState(lines)
    Row(
        Modifier
            .fillMaxWidth()
            .height(LOG_HEAD)
            .then(if (onToggle != null) Modifier.clickable(onClickLabel = if (open) "طي" else "فتح", onClick = onToggle) else Modifier)
            .padding(start = 14.dp, end = if (onToggle != null) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CardMark(AppIcons.Log, "", 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Label("سجل العمليات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (last != null) {
                val r = remember(last.id, last.text) { LogText.of(last.text) }
                Hint((r.at?.let { Words.clock(it, tenths = true) + "  " } ?: r.name?.let { Words.apart(it) + ": " } ?: "") + r.text, maxLines = 1)
            } else Hint(Words.lines(shown), maxLines = 1)
        }
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(copied) { if (copied) { delay(1_400); copied = false } }
        IconButton(onClick = { clipboard.setText(AnnotatedString(all.reversed().joinToString("\n") { it.text })); copied = true }) {
            Icon(if (copied) AppIcons.Done else AppIcons.Copy, "نسخ السجل", Modifier.size(20.dp), tint = if (copied) Good.ink else scheme.primary)
        }
        if (onToggle != null) Icon(
            Icons.Filled.KeyboardArrowDown, null,
            Modifier.size(28.dp).graphicsLayer { rotationZ = 180f * fold() }, tint = scheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LogLines(shown: List<LogLine>, filter: LogFilter, page: androidx.compose.foundation.ScrollState?, modifier: Modifier) {
    // 3.0.55: at its top the list keeps to the newest line (a list holds on to the line it shows first, so new ones came in
    // above it, out of sight); scrolled down to read, it stays where it is
    val list = androidx.compose.runtime.key(filter) { androidx.compose.foundation.lazy.rememberLazyListState() }
    val newest = shown.firstOrNull()?.id
    val seen = remember(filter) { arrayOf(newest) }
    if (seen[0] != newest) {
        seen[0] = newest
        val atTop = Snapshot.withoutReadObservation { list.firstVisibleItemIndex == 0 && !list.isScrollInProgress }
        if (atTop) list.requestScrollToItem(0)
    }
    // the newest line there was while the top was in view: what has come since is counted from it
    val away by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    var known by remember(filter) { mutableStateOf(newest) }
    if (!away && known != newest) known = newest
    val scope = rememberCoroutineScope()
    val bar = LocalBarFold.current
    val within = remember(page, bar) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val p = page ?: return Offset.Zero
                return if (available.y >= 0f || !p.canScrollForward) Offset.Zero else Offset(0f, -p.dispatchRawDelta(-available.y))
            }
            // the app's bar folds away as a page goes on under it: this panel ends over it
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { bar?.aside(); return Offset.Zero }
        }
    }
    Box(modifier) {
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize().softEnds(18.dp, { list.gone() / 30f }, { list.left() / 30f }).nestedScroll(within),
            state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 14.dp)
        ) {
            items(shown, key = { it.id }) { LogLineRow(it) }
            if (shown.isEmpty()) item(key = "logEmpty") { Hint("لا توجد أسطر هنا بعد.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        ListRail(list, remember(list) { RailHold() }, right = false, top = 6.dp, foot = 14.dp) { k ->
            shown.getOrNull(k)?.let { l ->
                val r = LogText.of(l.text)
                (r.at?.let { Words.clock(it) } ?: r.name?.let { Words.apart(it) } ?: "السطر ${shown.size - k}") to "${shown.size - k} / ${shown.size}"
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            away, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            enter = androidx.compose.animation.fadeIn(Motion.quick()) + androidx.compose.animation.scaleIn(Motion.soft(), initialScale = 0.8f),
            exit = androidx.compose.animation.fadeOut(Motion.quick()) + androidx.compose.animation.scaleOut(Motion.soft(), targetScale = 0.8f)
        ) {
            val fresh = known?.let { k -> shown.indexOfFirst { it.id <= k } }?.coerceAtLeast(0) ?: 0
            LiquidButton(
                onClick = { scope.launch { if (list.firstVisibleItemIndex > 30) list.scrollToItem(12); list.animateScrollToItem(0) } },
                material = GlassMaterial.Tinted, minHeight = 36.dp,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(20.dp))
                Label(if (fresh > 0) freshLines(fresh) else "الأحدث", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
