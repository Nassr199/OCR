package com.abdulrahman.hardsubocr.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssKaraoke
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.ui.theme.Label
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// ============================================================================ the syllables of a line, sung one after another (3.0.59)
//
// Aegisub's karaoke mode (src/ass_karaoke.cpp, audio_karaoke.cpp) under a finger: the line's words on its time, each from its own
// beginning to the next one's; a border is taken with a finger, a word is cut at a letter, and all of them are timed at once by
// touching a key as each is sung.

private val KINDS = listOf(null to "بدون", "k" to "فوري", "kf" to "تدريجي", "ko" to "مع الحد")

@Composable
internal fun KaraokeTags(hands: LineHands, film: ToolFilm?, i: Int?) {
    val ed = hands.ed
    val e = hands.first ?: return
    val l = hands.line
    val kind = AssKaraoke.kind(l)
    val parts = remember(l) { AssKaraoke.parts(l) }
    fun long(a: Long, b: Long) = ((b - a) / 10).toInt().coerceAtLeast(1)
    val whole = long(e.startMs, e.endMs)
    Segmented(KINDS, if (KINDS.any { it.first == kind }) kind else "k", small = true) { to ->
        hands.holds()
        hands.whole { x, y ->
            val s = ed.styleOf(y)
            val n = AssLine.inOrder(x, AssKaraoke.written(x, to, AssKaraoke.parts(x).ifEmpty { AssKaraoke.even(x.plain, AssKaraoke.words(x.plain), long(y.startMs, y.endMs)) }), s)
            // (3.0.64: as the line is read: an Arabic one from the right)
            if (to == "kf" && !x.fills) AssLine.filled(n, n.fromRight, s) else n
        }
    }
    if (kind == null) { ToolNote("يُقسم السطر إلى مقاطع تتلوّن واحدًا بعد آخر مع الغناء، من اللون الثانوي إلى الأساسي."); return }
    // the way the syllables fill: from where the line begins, or the other
    if (kind == "kf") Segmented(listOf(true to "من اليمين", false to "من اليسار"), l.fillsFromRight, small = true) { right -> hands.holds(); hands.whole { x, y -> AssLine.filled(x, right, ed.styleOf(y)) } }
    if (hands.lines.size == 1 && i != null) {
        val rtl = l.fromRight
        fun put(p: List<AssKaraoke.Part>, held: Boolean) = ed.retag(listOf(i), if (held) hands.key else null) { _, x, y -> AssLine.inOrder(x, AssKaraoke.written(x, kind, p), ed.styleOf(y)) }
        var picked by remember { mutableIntStateOf(-1) }
        val said: (Int) -> String = { k -> parts.getOrNull(k)?.let { l.plain.substring(it.at.coerceAtMost(l.plain.length), (parts.getOrNull(k + 1)?.at ?: l.plain.length).coerceIn(it.at, l.plain.length)) }?.trim() ?: "" }
        SyllableStrip(rtl, parts, whole, said, picked, { picked = if (it == picked) -1 else it }, { hands.holds() }, { put(it, true) }) { film?.let { ((ed.playheadMs ?: 0L) - e.startMs).toInt() } }
        val k = picked.takeIf { it in parts.indices && said(it).isNotEmpty() }
        if (k != null) {
            val t = AssKaraoke.times(parts)
            val range = 0.0..(whole * 10.0)
            // (as the strip above them has them: the beginning where the line begins)
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Named("البداية", t[k] * 10, range) { ms -> hands.holds(); put(border(parts, k, (ms / 10.0).roundToInt(), whole), true) }
                    Spacer(Modifier.weight(1f))
                    Named("النهاية", t[k + 1] * 10, range) { ms -> hands.holds(); put(border(parts, k + 1, (ms / 10.0).roundToInt(), whole), true) }
                }
            }
            Letters(said(k)) { n -> put(AssKaraoke.cut(l.plain, parts, l.plain.indexOf(said(k), parts[k].at).coerceAtLeast(parts[k].at) + n), false) }
            ToolNote("انقر حرفًا ليبدأ منه مقطع جديد.")
            if (k > 0 && said(k - 1).isNotEmpty()) PanelRow(EditorTool(AppIcons.Merge, "دمج مع المقطع السابق")) { put(AssKaraoke.join(parts, k), false); picked = k - 1 }
        } else {
            if (film != null) TapToTime(hands, film, i, whole, parts, said) { put(it, true) }
            ToolNote(
                when (kind) {
                    "kf" -> "يمتلئ المقطع باللون الأساسي تدريجيًا خلال مدته."
                    "ko" -> "يتحوّل المقطع إلى اللون الأساسي عند بدايته، ولا يظهر حدّه قبلها."
                    else -> "يتحوّل المقطع إلى اللون الأساسي دفعة واحدة عند بدايته."
                }
            )
        }
    }
}

/** The border number [k] (0: where the first begins) put at [at], hundredths of a second, between those beside it. */
private fun border(parts: List<AssKaraoke.Part>, k: Int, at: Int, whole: Int): List<AssKaraoke.Part> {
    val quiet = parts.size > 1 && parts[0].at == parts[1].at
    // (before the first there is silence, as long as it begins later than the line does)
    val p = if (quiet) parts else listOf(AssKaraoke.Part(parts[0].at, 0)) + parts
    val j = if (quiet) k else k + 1
    val t = AssKaraoke.times(p).toMutableList()
    if (j !in t.indices || j == 0) return parts
    val low = if (j == 1) 0 else t[j - 1] + 1
    val high = if (j == t.lastIndex) max(whole, t[j]) else t[j + 1] - 1
    t[j] = at.coerceIn(low, max(low, high))
    return AssKaraoke.timed(p, t).let { if (it[0].cs == 0) it.drop(1) else it }
}

/** The syllables on the line's time, which goes the way the line is read (3.0.64: that of an Arabic one from the right); a border under a finger goes with it. */
@Composable
private fun SyllableStrip(
    rtl: Boolean, parts: List<AssKaraoke.Part>, whole: Int, said: (Int) -> String, picked: Int, onPick: (Int) -> Unit, onHold: () -> Unit, onParts: (List<AssKaraoke.Part>) -> Unit, film: () -> Int?
) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val view = LocalView.current
    val measurer = rememberTextMeasurer(24)
    val now by rememberUpdatedState(parts)
    val all by rememberUpdatedState(max(whole, AssKaraoke.times(parts).last()).coerceAtLeast(1))
    val pick by rememberUpdatedState(onPick)
    val holds by rememberUpdatedState(onHold)
    val act by rememberUpdatedState(onParts)
    val words by rememberUpdatedState(said)
    val back by rememberUpdatedState(rtl)
    var held by remember { mutableIntStateOf(-1) }
    val lit by animateFloatAsState(if (held >= 0) 1f else 0f, Motion.quick(), label = "syllable")
    val text = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier
                .fillMaxWidth().height(74.dp)
                .semantics { contentDescription = "المقاطع" }
                .pointerInput(Unit) {
                    val pad = SIDE.toPx()
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        val was = now
                        val t = AssKaraoke.times(was)
                        val room = size.width - 2 * pad
                        val total = all
                        val rtl = back
                        fun x(cs: Int) = if (rtl) pad + room - room * cs / total else pad + room * cs / total
                        val near = t.indices.filter { it > 0 || was.size < 2 || was[0].at != was[1].at }.minBy { abs(x(t[it]) - d.position.x) }
                        val takes = abs(x(t[near]) - d.position.x) < 20.dp.toPx()
                        var dx = 0f; var dy = 0f
                        var began = false
                        var last = -1
                        try {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                                if (!c.pressed) {
                                    if (!began && abs(dx) < viewConfiguration.touchSlop && abs(dy) < viewConfiguration.touchSlop) {
                                        c.consume()
                                        val k = t.indexOfLast { if (rtl) x(it) >= d.position.x else x(it) <= d.position.x }
                                        if (k in was.indices && words(k).isNotEmpty()) { view.feel(false); pick(k) }
                                    }
                                    break
                                }
                                val m = c.positionChange()
                                dx += m.x; dy += m.y
                                if (!began) {
                                    val slop = viewConfiguration.touchSlop
                                    if (!takes || abs(dy) > slop && abs(dy) > abs(dx)) { if (abs(dy) > slop) return@awaitEachGesture; continue }
                                    if (abs(dx) < slop * 0.6f) continue
                                    began = true; held = near; dx = 0f
                                    holds(); view.feel(false)
                                }
                                c.consume()
                                val to = (t[near] + (if (rtl) -dx else dx) / room * total).roundToInt()
                                if (to != last) { last = to; act(border(was, near, to, total)) }
                            }
                        } finally { held = -1 }
                    }
                }
                .drawBehind {
                    val pad = SIDE.toPx()
                    val box = Rect(pad, 7.dp.toPx(), size.width - pad, size.height - 15.dp.toPx())
                    val t = AssKaraoke.times(now)
                    fun x(cs: Float) = if (rtl) box.right - box.width * cs / all else box.left + box.width * cs / all
                    fun x(cs: Int) = x(cs.toFloat())
                    drawRoundRect(ink.copy(alpha = 0.055f), Offset(pad - 8.dp.toPx(), 0f), Size(size.width - 2 * pad + 16.dp.toPx(), size.height), CornerRadius(13.dp.toPx()))
                    val per = listOf(10, 25, 50, 100, 200, 500, 1000).firstOrNull { box.width * it / all >= 9.dp.toPx() } ?: 3_000
                    var s = per
                    while (s < all) { val big = s % 100 == 0; drawLine(ink.copy(alpha = if (big) 0.3f else 0.15f), Offset(x(s), size.height - (if (big) 7 else 4).dp.toPx()), Offset(x(s), size.height), 1.dp.toPx()); s += per }
                    val gap = 1.dp.toPx()
                    val round = CornerRadius(9.dp.toPx())
                    for (k in now.indices) {
                        val a = minOf(x(t[k]), x(t[k + 1])) + gap; val b = maxOf(x(t[k]), x(t[k + 1])) - gap
                        if (b - a < 1f) continue
                        val word = words(k)
                        if (word.isEmpty()) { drawRoundRect(ink.copy(alpha = 0.16f), Offset(a, box.top), Size(b - a, box.height), round, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))); continue }
                        val on = k == picked
                        drawRoundRect(scheme.primary.copy(alpha = if (on) 0.42f else if (k % 2 == 0) 0.2f else 0.13f), Offset(a, box.top), Size(b - a, box.height), round)
                        val room = b - a - 6.dp.toPx()
                        if (room > 9.dp.toPx()) {
                            val m = measurer.measure(word, text.copy(color = ink), TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = room.toInt()))
                            drawText(m, topLeft = Offset(a + 3.dp.toPx() + (room - m.size.width) / 2f, box.center.y - m.size.height / 2f))
                        }
                    }
                    for (k in t.indices) {
                        val on = k == held
                        val w = (if (on) 2f + lit else 1.6f).dp.toPx()
                        drawLine(scheme.primary.copy(alpha = if (on) 1f else 0.75f), Offset(x(t[k]), box.top), Offset(x(t[k]), box.bottom + 2.dp.toPx()), w)
                        drawCircle(scheme.primary, (if (on) 4f + 1.6f * lit else 3.4f).dp.toPx(), Offset(x(t[k]), box.bottom + 4.dp.toPx()))
                    }
                    film()?.let { it / 10f }?.takeIf { it in 0f..all.toFloat() }?.let { f -> val at = x(f); drawLine(ink.copy(alpha = 0.6f), Offset(at, 2.dp.toPx()), Offset(at, size.height - 2.dp.toPx()), 1.4.dp.toPx()) }
                }
        )
    }
}
private val SIDE = 16.dp

/** The letters of a syllable, each a place it may be cut at. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Letters(word: String, onCut: (Int) -> Unit) {
    val rtl = remember(word) { com.abdulrahman.hardsubocr.core.TagLine.parse(word).fromRight }
    // (a mark goes with the letter it is on)
    val cells = remember(word) {
        val out = ArrayList<Pair<Int, String>>()
        for ((k, c) in word.withIndex()) {
            val joins = out.isNotEmpty() && (Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() || it == Character.FORMAT.toInt() } || c.isWhitespace() || c.isLowSurrogate())
            if (joins) out[out.lastIndex] = out.last().let { it.first to it.second + c } else out.add(k to c.toString())
        }
        out
    }
    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((n, c) in cells) Box(Modifier.size(30.dp, 36.dp).tapped(if (n == 0) null else "بدء مقطع من $c", 9.dp, enabled = n > 0, restLight = 0.055f) { onCut(n) }, contentAlignment = Alignment.Center) {
                Text(c.trim(), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** All the syllables timed at once: the line is played, and the key is touched as each begins, and as the last one ends. */
@Composable
private fun TapToTime(hands: LineHands, film: ToolFilm, i: Int, whole: Int, parts: List<AssKaraoke.Part>, said: (Int) -> String, onParts: (List<AssKaraoke.Part>) -> Unit) {
    val ed = hands.ed
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    /** The syllables that have letters, as they were when it began; null: not at it. */
    var run by remember { mutableStateOf<List<AssKaraoke.Part>?>(null) }
    var next by remember { mutableIntStateOf(0) }
    val marks = remember { ArrayList<Int>() }
    // the film's time between two words of the player on it
    val clock = remember { LongArray(2) }
    LaunchedEffect(run != null) {
        if (run == null) return@LaunchedEffect
        launchClock(ed, clock)
    }
    LaunchedEffect(run != null) {
        if (run == null) return@LaunchedEffect
        // the line is over, or was stopped
        var played = false
        snapshotFlow { film.player.paused }.collect { p -> if (!p) played = true else if (played) run = null }
    }
    val lit by animateFloatAsState(if (run != null) 1f else 0f, Motion.quick(), label = "taps")
    val start = ed.cues.getOrNull(i)?.e?.startMs ?: return
    fun begin() {
        val p = parts.filterIndexed { k, _ -> said(k).isNotEmpty() }
        if (p.isEmpty()) return
        marks.clear(); next = 0; clock[0] = start; clock[1] = 0L
        hands.holds()
        run = p
        film.play(ed, i)
    }
    fun mark(up: Long) {
        val p = run ?: return
        if (clock[1] == 0L) return
        val ms = clock[0] + ((up - clock[1]).coerceIn(0, 120) * film.player.speed).toLong()
        val cs = ((ms - start) / 10.0).roundToInt().coerceIn((marks.lastOrNull() ?: -1) + 1, max(whole, (marks.lastOrNull() ?: -1) + 1))
        marks.add(cs); next++
        view.feel(false)
        // those not sung yet share what is left, by their letters
        val done = marks.size
        val times = ArrayList<Int>(marks)
        if (done < p.size + 1) {
            val plain = hands.line.plain
            val rest = AssKaraoke.even(plain, p.drop(done - 1).map { it.at }, (whole - cs).coerceAtLeast(p.size - done + 1))
            var t = cs
            for (r in rest) { t += r.cs; times.add(t) }
        }
        val out = ArrayList<AssKaraoke.Part>()
        if (times[0] > 0) out.add(AssKaraoke.Part(p[0].at, times[0]))
        for (k in p.indices) out.add(p[k].copy(cs = (times[k + 1] - times[k]).coerceAtLeast(1)))
        onParts(out)
        if (done > p.size) { run = null; if (!film.player.paused) film.player.togglePause() }
    }
    val tap by rememberUpdatedState { up: Long -> if (run == null) begin() else mark(up) }
    val p = run
    Row(
        Modifier
            .fillMaxWidth().height(if (p == null) 44.dp else 58.dp)
            .semantics { contentDescription = "توقيت بالنقر"; onClick { tap(SystemClock.uptimeMillis()); true } }
            .drawBehind { drawRoundRect(lerp(scheme.primary.copy(alpha = 0.16f), scheme.primary, lit), cornerRadius = CornerRadius(16.dp.toPx())) }
            // (it is taken as the finger comes down, not as it leaves)
            .pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); tap(d.uptimeMillis) } }
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = lerp(scheme.primary, scheme.onPrimary, lit)
        if (p == null) {
            Icon(AppIcons.Tap, null, Modifier.size(20.dp), tint = ink)
            Spacer(Modifier.width(9.dp))
            Label("توقيت بالنقر", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = ink)
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val last = next >= p.size
            Label(if (last) "انقر عند نهاية آخر مقطع" else "انقر عند بداية", fontSize = 12.sp, color = ink.copy(alpha = 0.85f))
            if (!last) Text(Words.apart(hands.line.plain.substring(p[next].at, p.getOrNull(next + 1)?.at ?: hands.line.plain.length).trim()), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
private suspend fun launchClock(ed: SubtitleEditor, clock: LongArray) = snapshotFlow { ed.playheadMs }.collect { ms -> if (ms != null) { clock[0] = ms; clock[1] = SystemClock.uptimeMillis() } }
