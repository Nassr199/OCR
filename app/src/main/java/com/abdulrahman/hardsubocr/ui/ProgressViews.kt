package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import java.util.Locale
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

private fun n(v: Int) = String.format(Locale.US, "%,d", v)

/** A small fact with its mark: the speed, the time left. */
@Composable
internal fun MarkedLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(7.dp))
        Hint(text, maxLines = 2)
    }
}

@Composable
fun ProgressCard(p: Progress, modifier: Modifier = Modifier) {
    val phase = LogText.phase(p.phase)
    Column(modifier.fillMaxWidth().glassCard().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(p.fraction, "الإجمالي")
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(swashTitle(phase.work.ifEmpty { "تجهيز المهمة" }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
                if (phase.by.isNotEmpty()) Hint(Words.ltr(phase.by), maxLines = 1)
                Text(
                    when {
                        p.stage == 1 -> Words.pictures(p.subtitlesFound) + " حتى الآن"
                        p.total > 0 -> "${n(p.done)} من ${Words.pictures(p.total)}"
                        else -> Words.pictures(p.done)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (p.speed > 0) MarkedLine(AppIcons.Bolt, String.format(Locale.US, "%.1f صورة في الثانية", p.speed))
                MarkedLine(AppIcons.Clock, (if (p.etaSec.isNaN()) "" else (if (p.stage == 1) "بقي للصور " else "بقي ").plus(Timestamps.human(p.etaSec)).replace(' ', '\u00A0') + " • ") + ("مضى " + Timestamps.human(p.elapsedSec)).replace(' ', '\u00A0'))
            }
        }
        p.decodeFraction?.let { d ->
            Spacer(Modifier.height(10.dp))
            ProgressLine(
                if (p.stage > 0) "1 · استخراج الصور" else "تحليل الفيديو",
                String.format(Locale.US, "%.1f%%", d.coerceIn(0f, 1f) * 100) +
                    (if (p.frames > 0) " • ${n(p.frames)} إطار" else "") +
                    (if (p.framesPerSec > 0) String.format(Locale.US, " • %.0f في الثانية", p.framesPerSec) else ""),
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
        Spacer(Modifier.height(12.dp))
        RowSpaced {
            StatTile("ناجحة", n(p.ok), Good.ink, Modifier.weight(1f))
            StatTile("فارغة", n(p.empty), Amber.ink, Modifier.weight(1f))
            StatTile("فاشلة", n(p.failed), if (p.failed > 0) Bad.ink else MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
        if (p.cached > 0 || p.retries > 0) {
            Spacer(Modifier.height(6.dp))
            Hint(listOfNotNull(if (p.cached > 0) "من ذاكرة الاستئناف: ${n(p.cached)}" else null, if (p.retries > 0) "إعادات المحاولة: ${n(p.retries)}" else null).joinToString("  •  "))
        }
    }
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
    val r = androidx.compose.runtime.remember(line.id, line.text) { LogText.of(line.text) }
    val (icon, tint) = when (r.kind) {
        LogText.Kind.READ -> AppIcons.Done to Good
        LogText.Kind.KEPT -> AppIcons.Storage to scheme.primary
        LogText.Kind.AGAIN -> AppIcons.Sync to Amber
        LogText.Kind.FAILED -> Icons.Filled.Close to Bad
        LogText.Kind.PICTURE -> AppIcons.Image to scheme.primary
        LogText.Kind.WARN -> Icons.Filled.Warning to Amber
        LogText.Kind.NOTE -> AppIcons.Info to scheme.onSurfaceVariant
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)) {
        androidx.compose.material3.Icon(icon, null, Modifier.padding(top = 1.dp).size(16.dp), tint = tint.ink)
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

/**
 * The live log as list items of the screen itself: the whole page scrolls as one, new lines appear
 * at the top without moving what you are reading (items are keyed), and nothing is cut to 10 lines.
 * No LazyColumn animateItem() springs (which caused gray fade-in flashes, white horizontal tearing
 * gaps, and sliced rows during fast streaming); inner edges overdraw by 1 px to seal sub-pixel seams.
 */
fun LazyListScope.logSection(lines: List<LogLine>, filter: LogFilter, onFilter: (LogFilter) -> Unit) {
    val shown = lines.keptBy(filter)
    item(key = "logHeader") {
        val all by androidx.compose.runtime.rememberUpdatedState(lines)
        LogHeader({ all }, shown.size, filter, onFilter, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
    }
    val firstId = shown.firstOrNull()?.id
    val lastId = shown.lastOrNull()?.id
    items(shown, key = { it.id }) { line ->
        val first = line.id == firstId
        val last = line.id == lastId
        val ground = MaterialTheme.colorScheme.surfaceContainer
        LogLineRow(
            line,
            Modifier
                .padding(horizontal = 16.dp)
                .drawBehind {
                    val topBleed = if (first) 0f else 1f
                    val botBleed = if (last) 0f else 1f
                    val r = 20.dp.toPx()
                    if (!first && !last) {
                        drawRect(color = ground, topLeft = Offset(0f, -topBleed), size = Size(size.width, size.height + topBleed + botBleed))
                    } else {
                        val topR = if (first) CornerRadius(r, r) else CornerRadius.Zero
                        val botR = if (last) CornerRadius(r, r) else CornerRadius.Zero
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(0f, -topBleed, size.width, size.height + botBleed),
                                    topLeft = topR, topRight = topR, bottomRight = botR, bottomLeft = botR
                                )
                            )
                        }
                        drawPath(path, ground)
                    }
                }
                .padding(top = if (first) 8.dp else 0.dp, bottom = if (last) 8.dp else 0.dp)
        )
    }
    if (shown.isEmpty()) item(key = "logEmpty") {
        Hint("لا توجد أسطر هنا بعد.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    }
}

/** 3.0.54: the log beside the dashboard on a wide screen: a card as tall as the screen, its title staying over the lines. */
@Composable
internal fun LogPane(lines: List<LogLine>, filter: LogFilter, onFilter: (LogFilter) -> Unit, modifier: Modifier = Modifier) {
    val shown = lines.keptBy(filter)
    // 3.0.55: at its top the list keeps to the newest line (a list holds on to the line it shows first, so new ones came in
    // above it, out of sight); scrolled down to read, it stays where it is
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val newest = shown.firstOrNull()?.id
    val seen = androidx.compose.runtime.remember(filter) { arrayOf(newest) }
    if (seen[0] != newest) {
        seen[0] = newest
        val atTop = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { list.firstVisibleItemIndex == 0 && !list.isScrollInProgress }
        if (atTop) list.requestScrollToItem(0)
    }
    Column(modifier.glassCard(refract = false).padding(top = 8.dp)) {
        val all by androidx.compose.runtime.rememberUpdatedState(lines)
        LogHeader({ all }, shown.size, filter, onFilter, Modifier.padding(start = 16.dp, end = 12.dp, bottom = 10.dp))
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 14.dp)) {
            items(shown, key = { it.id }) { LogLineRow(it) }
            if (shown.isEmpty()) item(key = "logEmpty") { Hint("لا توجد أسطر هنا بعد.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
    }
}

@Composable
private fun LogHeader(lines: () -> List<LogLine>, shown: Int, filter: LogFilter, onFilter: (LogFilter) -> Unit, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(swashTitle("سجل العمليات"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Hint(Words.lines(shown), Modifier.weight(1f))
            TextButton(onClick = { clipboard.setText(AnnotatedString(lines().reversed().joinToString("\n") { it.text })) }) {
                androidx.compose.material3.Icon(AppIcons.Copy, null, Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)); Text("نسخ")
            }
        }
        Segmented(LOG_FILTERS, filter) { onFilter(it) }
    }
}
