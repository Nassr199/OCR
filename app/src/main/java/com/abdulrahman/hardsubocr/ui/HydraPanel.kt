package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssClip
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.Hydra
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.ink
import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

// ============================================================================ HYDRA (3.0.63)
//
// What HYDRA of Aegisub does ([Hydra]), in the tags' own panel: its tags are chosen with the tools a line's own are set with, what
// comes of them is seen on the film while nothing is written yet, and one touch puts it into every line that is meant.

/** What HYDRA is to do: its window's four buttons. */
internal enum class HydraWay(val title: String) { TAGS("وسوم"), CHANGE("تحوّل"), GRADIENT("تدرّج"), SPECIAL("وظائف") }

/** A tool of the line that sets here what HYDRA is to put into it: a page of its own. */
internal data class InTray(val page: TagPage)

@Stable
internal class HydraDesk(val hands: LineHands) {
    val ed get() = hands.ed
    var way by mutableStateOf(HydraWay.TAGS)
    var special by mutableStateOf<Hydra.Special?>(null)
    /** All that is asked, but for the tags the tools have laid by ([LineHands.laid]). */
    var ask by mutableStateOf(Hydra.Ask())
    /** How long each way of a change there and back is, and the first and the last part of a line in three, ms. */
    var turn by mutableStateOf(500.0); var first by mutableStateOf(300.0); var last by mutableStateOf(300.0)

    /** What is wished for: how, and of which lines. */
    data class Wish(val way: HydraWay, val special: Hydra.Special?, val ask: Hydra.Ask, val drawn: List<com.abdulrahman.hardsubocr.core.AssPoint>, val ids: List<Long>, val lines: List<SubEntry>) {
        /** Its tags, as they are written. */
        val tags: String get() = ask.tags.written()
    }
    val wish: Wish? by derivedStateOf {
        if (ed.head == null) return@derivedStateOf null
        val sp = if (way == HydraWay.SPECIAL) special else null
        val c = if (sp == Hydra.Special.OVERLAPS) ed.cues.toList() else hands.lines.mapNotNull { ed.cues.getOrNull(it) }
        val t = ask.tags.and(hands.laid)
        // (what does not change in time or from letter to letter goes with the tags alone)
        val a = ask.copy(tags = if (way == HydraWay.TAGS) t else t.copy(flags = emptySet(), align = null, fade = null, oneRow = false))
        val all = when {
            way == HydraWay.GRADIENT -> a.copy(place = Hydra.Place.START, add = 0.0)
            sp == Hydra.Special.BACK_AND_FORTH -> a.copy(shift = turn)
            sp == Hydra.Special.THREE -> a.copy(t1 = first, t2 = last)
            way == HydraWay.CHANGE -> a.copy(place = if (a.place == Hydra.Place.MARK && a.mode == Hydra.Mode.NORMAL) a.place else Hydra.Place.START)
            else -> a
        }
        if (c.isEmpty() || way == HydraWay.SPECIAL && sp == null) null else Wish(way, sp, if (c.size == 1) all.copy(only = Hydra.Only()) else all, if (sp?.strokes != null) hands.drawn else emptyList(), c.map { it.id }, c.map { it.e })
    }

    /** What comes of a wish. [by]: what comes in place of each line, by its id; [count]: how many come in place of those that change; [why]: what stands in the way. */
    class Made(val wish: Wish, val by: Map<Long, List<SubEntry>>, val changed: Int, val count: Int, val why: String?, val picked: List<Int>? = null)
    var made by mutableStateOf<Made?>(null); private set
    /** The wish that was granted, with the lines as they have been since: nothing of it is left to do. */
    private var done by mutableStateOf<Wish?>(null)
    val isDone: Boolean get() = done != null && done == wish

    private val boxes = HashMap<Any, IntArray?>()

    /** What would come of [w]; not for the screen's own thread. */
    private fun make(w: Wish, fonts: FontShelf?): Made {
        val head = ed.head; val (rx, ry) = ed.playRes
        fun none(why: String?) = Made(w, emptyMap(), 0, 0, why)
        if (w.special != Hydra.Special.OVERLAPS && w.way != HydraWay.SPECIAL && !w.ask.tags.let { if (w.way == HydraWay.TAGS) it.any else it.written().isNotEmpty() }) return none(null)
        val h = Hydra(ed::styleOf, rx, ry); val stripes = w.way == HydraWay.GRADIENT && (w.ask.gradient == Hydra.Gradient.VERTICAL || w.ask.gradient == Hydra.Gradient.HORIZONTAL)
        var lines = w.lines
        if (stripes && head != null && fonts != null) {
            // stripes are cut out of a rectangle: where a line has none, out of the place its letters take
            fun bare(e: SubEntry) = AssLine.clip(TagLine.parse(e.text))?.let { it.drawing != null } ?: true
            val need = lines.filter { bare(it) && (it.text to it.info) !in boxes }
            if (need.isNotEmpty()) { if (boxes.size > 200) boxes.clear(); for ((e, b) in need.zip(boxesOf(fonts, head, ed.after, need))) boxes[e.text to e.info] = b }
            lines = lines.map { e -> if (!bare(e)) e else boxes[e.text to e.info]?.let { b -> e.copy(text = AssLine.clipped(TagLine.parse(e.text), AssClip(b[0], b[1], b[2], b[3], false)).toString()) } ?: e }
        }
        val need = w.special?.strokes
        if (need != null) {
            val p = w.drawn; fun n(d: Double) = AssStyle.short(d, 1)
            val has = Regex("\\\\i?clip\\(m( -?[\\d.]+){2} l( -?[\\d.]+){${4 * need - 2}}")
            if (p.size == 2 * need) lines = lines.map { e -> TagLine.parse(e.text).without("clip", "iclip").begun(listOf(AssTag("clip", "(m ${n(p[0].x)} ${n(p[0].y)} l ${p.drop(1).joinToString(" ") { "${n(it.x)} ${n(it.y)}" }})"))).let { e.copy(text = it.toString()) } }
            else if (lines.none { has.containsMatchIn(it.text) }) return none(if (need == 1) "اسحب على الفيديو باتجاه الظل." else if (p.isEmpty()) "اسحب على الفيديو طولًا يمثل الحجم الأول." else "اسحب الآن الطول الذي يمثل الحجم الأخير.")
        }
        val d = try {
            when (w.way) { HydraWay.TAGS -> h.apply(lines, w.ask); HydraWay.CHANGE -> h.transform(lines, w.ask); HydraWay.GRADIENT -> h.gradient(lines, w.ask); HydraWay.SPECIAL -> h.special(w.special!!, lines, w.ask) }
        } catch (s: Hydra.Stop) { return none(HydraWords.why(s.why, w)) }
        val by = LinkedHashMap<Long, List<SubEntry>>()
        for ((k, out) in d.lines.groupBy { it.of }) {
            val e = w.lines[k]; val was = TagLine.parse(e.text); val style = ed.styleOf(e)
            // (letters of an Arabic line that have come apart by tags stay in their order)
            val now = out.map { o -> if (o.e.text == e.text) o.e else o.e.copy(text = AssLine.inOrder(was, TagLine.parse(o.e.text), style).toString()) }
            if (now.size != 1 || now[0] != e) by[w.ids[k]] = now
        }
        // (a line whose stripes come to nothing keeps no rectangle for them)
        if (d.changed == 0) by.clear()
        return Made(w, by, if (d.picked != null) d.picked.size else by.size, by.values.sumOf { it.size }, if (by.isEmpty() && d.picked.isNullOrEmpty()) HydraWords.why(if (d.picked != null) null else d.whys.firstOrNull { it != Hydra.Why.NOT_MEANT } ?: d.whys.firstOrNull(), w) else null, d.picked)
    }

    /** As long as it is there: what is wished for is seen on the film. */
    suspend fun works(fonts: FontShelf?) = snapshotFlow { wish to isDone }.collectLatest { (w, granted) ->
        val m = if (w == null || granted) null else withContext(Dispatchers.Default) { make(w, fonts) }
        made = m; ed.trial = m?.by?.takeIf { it.isNotEmpty() }
    }
    fun rests() { made = null; ed.trial = null }
    /** For the tests' pictures. */
    internal fun makeForTest(fonts: FontShelf?) { wish?.let { w -> made = make(w, fonts); ed.trial = made?.by?.takeIf { it.isNotEmpty() } } }

    /** It is put into the lines. What there is to say of it. */
    fun grant(): String? {
        val m = made ?: return null
        ed.trial = null
        if (m.picked != null) { ed.markOnly(m.picked); done = wish; return "حُدّد ${Words.lines(m.picked.size)}" }
        if (m.by.isEmpty()) return null
        ed.remake(m.by)
        if (m.wish.special?.strokes != null) hands.drawn = emptyList()
        made = null; done = wish
        return if (m.count > m.changed) "صار ${Words.lines(m.changed)} ${Words.lines(m.count)} (يمكن التراجع)" else "طُبّق على ${Words.ofLines(m.changed)} (يمكن التراجع)"
    }
}

/** So many strokes on the film tell what it needs to know, where the line has no drawn clip of its own; null: it needs none. */
internal val Hydra.Special.strokes: Int? get() = when (this) { Hydra.Special.SHADOW_FROM_CLIP -> 1; Hydra.Special.SIZE_FROM_CLIP -> 2; else -> null }

/** HYDRA's functions as they are told to a person. */
internal object HydraWords {
    class Said(val title: String, val note: String)

    val SPECIAL: List<Pair<String, List<Hydra.Special>>> = listOf(
        "الظل والحجم" to listOf(Hydra.Special.DEPTH, Hydra.Special.SHADOW_FROM_CLIP, Hydra.Special.SPLIT_SHADOW, Hydra.Special.SIZE_FROM_CLIP, Hydra.Special.X_TO_Y, Hydra.Special.Y_TO_X),
        "الاقتصاص والرسم" to listOf(Hydra.Special.TURN_CLIP, Hydra.Special.CLIP_TO_DRAWING, Hydra.Special.DRAWING_TO_CLIP, Hydra.Special.CHECKERS),
        "الحركة والتوقيت" to listOf(Hydra.Special.BACK_AND_FORTH, Hydra.Special.THREE, Hydra.Special.OVERLAPS),
        "الوسوم" to listOf(Hydra.Special.CLEAN, Hydra.Special.SORT, Hydra.Special.COLOR_FIRST, Hydra.Special.STRIKEOUT)
    )
    fun say(s: Hydra.Special): Said = when (s) {
        Hydra.Special.DEPTH -> Said("تجسيم الظل", "يملأ ما بين الحروف وظلها بلون الظل، طبقة فوق طبقة")
        Hydra.Special.SHADOW_FROM_CLIP -> Said("اتجاه الظل", "بخط يُسحب على الفيديو، ويبقى بُعد الظل كما هو")
        Hydra.Special.SPLIT_SHADOW -> Said("ظل أفقي ورأسي", "بُعدان منفصلان بدل بُعد واحد")
        Hydra.Special.SIZE_FROM_CLIP -> Said("تحوّل الحجم بالقياس", "بطولين يُسحبان على الفيديو: الحجم الأول ثم الأخير")
        Hydra.Special.X_TO_Y -> Said("التحجيم الأفقي إلى الرأسي", "يصبح الرأسي مثل الأفقي")
        Hydra.Special.Y_TO_X -> Said("التحجيم الرأسي إلى الأفقي", "يصبح الأفقي مثل الرأسي")
        Hydra.Special.TURN_CLIP -> Said("عكس الاقتصاص", "ما كان يظهر يختفي، وما كان مخفيًا يظهر")
        Hydra.Special.CLIP_TO_DRAWING -> Said("الاقتصاص إلى رسم", "شكل بمكان الاقتصاص وحدوده بدل النص")
        Hydra.Special.DRAWING_TO_CLIP -> Said("الرسم إلى اقتصاص", "حدود الرسم اقتصاصًا للسطر")
        Hydra.Special.CHECKERS -> Said("اقتصاص مربعات", "مربعات متبادلة كرقعة الشطرنج")
        Hydra.Special.BACK_AND_FORTH -> Said("تحوّل ذهابًا وإيابًا", "من شكل السطر إلى الوسوم المختارة، ثم عودة، طوال مدته")
        Hydra.Special.THREE -> Said("تقسيم السطر إلى ثلاثة أجزاء", "جزء أول وجزء أخير بالمدة المحددة، وما بينهما")
        Hydra.Special.OVERLAPS -> Said("تحديد الأسطر المتداخلة", "كل سطر يبدأ قبل نهاية سطر سابق")
        Hydra.Special.CLEAN -> Said("تنظيف الوسوم", "يزيل المكرر والفارغ، ويقرّب الأرقام الطويلة")
        Hydra.Special.SORT -> Said("ترتيب الوسوم", "بترتيب واحد في كل الأسطر")
        Hydra.Special.COLOR_FIRST -> Said("نقل اللون إلى بداية السطر", "وسوم اللون التي داخل السطر تصبح في بدايته")
        Hydra.Special.STRIKEOUT -> Said("المشطوب إلى الوسوم المختارة", "كل كلام يتوسطه خط يأخذ الوسوم بدل الخط")
    }

    fun place(p: Hydra.Place): Said = when (p) {
        Hydra.Place.START -> Said("بداية السطر", "على السطر كله")
        Hydra.Place.BEFORE_LAST -> Said("قبل آخر حرف", "على الحرف الأخير وحده")
        Hydra.Place.SHARE -> Said("عند جزء من السطر", "بنسبة من طول كل سطر")
        Hydra.Place.EVERY_LETTER -> Said("كل حرف", "وسوم قبل كل حرف")
        Hydra.Place.EVERY_WORD -> Said("كل كلمة", "وسوم قبل كل كلمة")
        Hydra.Place.POSITION -> Said("بعد عدد من الحروف", "والعدد السالب من نهاية السطر")
        Hydra.Place.SECTION -> Said("على كلمة أو عبارة", "ثم يعود السطر بعدها كما كان")
        Hydra.Place.PATTERN -> Said("قبل كلمة أو عبارة", "وبعلامة * داخلها يُحدَّد الموضع بدقة")
        Hydra.Place.MARK -> Said("موضع في نص السطر", "للأسطر التي لها النص نفسه، مثل طبقات اللوحة")
        Hydra.Place.BELL -> Said("مكان العلامة {•}", "تحلّ الوسوم محلها")
        Hydra.Place.WAVE -> Said("مكان العلامة {~}", "تحلّ الوسوم محلها")
        Hydra.Place.BREAK -> Said("مكان فاصل السطرين", "يصبح السطران سطرًا واحدًا")
    }

    /** Why nothing comes of it. */
    fun why(w: Hydra.Why?, of: HydraDesk.Wish): String = when (w) {
        null -> "لا أسطر متداخلة في الملف."
        Hydra.Why.DRAWING -> if (of.special == Hydra.Special.DRAWING_TO_CLIP) "لا رسم في السطر." else "السطر رسم وليس نصًا."
        Hydra.Why.NO_TEXT -> if (of.ask.place == Hydra.Place.SECTION || of.ask.place == Hydra.Place.PATTERN) "اكتب الكلمة أو العبارة." else if (of.ask.place == Hydra.Place.MARK) "حدّد الموضع في نص السطر." else "لا نص في السطر."
        Hydra.Why.NOT_FOUND -> "العبارة غير موجودة في السطر."
        Hydra.Why.OTHER_TEXT -> "نص السطر غير النص الذي حُدّد الموضع فيه."
        Hydra.Why.SHORT -> when { of.way == HydraWay.GRADIENT -> "السطر أقصر من أن يتدرّج بهذه الخطوة."; of.special != null -> "حدّد المدة."; else -> "السطر أقصر من هذا العدد." }
        Hydra.Why.NO_MARK -> if (of.ask.place == Hydra.Place.BELL || of.ask.place == Hydra.Place.WAVE) "العلامة غير موجودة في السطر." else "اختر وسمًا واحدًا على الأقل."
        Hydra.Why.NO_BREAK -> "السطر في صف واحد."
        Hydra.Why.ALREADY -> if (of.way == HydraWay.SPECIAL) "لا شيء يتغيّر في السطر." else "القيم نفسها في السطر."
        Hydra.Why.ONE_LINE -> "يتدرّج هذا النوع بين سطرين أو أكثر: حدّد الأسطر من القائمة."
        Hydra.Why.NO_SHADOW -> "لا ظل للسطر."
        Hydra.Why.NO_CLIP -> if (of.way == HydraWay.GRADIENT) "لا يظهر من السطر شيء يُقسَّم." else "لا اقتصاص في السطر."
        Hydra.Why.NO_STRIKEOUT -> "لا كلام يتوسطه خط في السطر."
        Hydra.Why.TOO_LONG -> if (of.special == Hydra.Special.THREE) "السطر أقصر من الجزأين معًا." else "الأجزاء أكثر مما يحتمله الملف: زِد حجم الخطوة."
        Hydra.Why.NOT_MEANT -> "لا سطر من المحددة بهذه الشروط."
    }
}

// ---------------------------------------------------------------------------- its page

/** The tools whose values it takes. */
private val TRAY = listOf(Triple(AppIcons.Font, "الخط", TagPage.FONT), Triple(AppIcons.Palette, "الألوان", TagPage.COLORS), Triple(AppIcons.Edges, "الحد والظل", TagPage.EDGES), Triple(AppIcons.Turn, "الدوران", TagPage.TURN))

@Composable
internal fun HydraPage(desk: HydraDesk, film: ToolFilm?, onGo: (Any) -> Unit) {
    val hands = desk.hands; val ask = desk.ask
    Segmented(HydraWay.entries.map { it to it.title }, desk.way) { desk.way = it }
    when (desk.way) {
        HydraWay.TAGS -> {
            Tray(desk, onGo)
            Column(Modifier.fillMaxWidth()) {
                PanelRow(EditorTool(AppIcons.Place, "موضع الوسوم", value = HydraWords.place(ask.place).title, opens = ToolOpens.PANEL, panel = TagPage.HYDRA_PLACE)) { onGo(TagPage.HYDRA_PLACE) }
                More(desk)
            }
        }
        HydraWay.CHANGE -> { Tray(desk, onGo); ChangePart(desk, film, onGo) }
        HydraWay.GRADIENT -> { Tray(desk, onGo); GradientPart(desk) }
        HydraWay.SPECIAL -> SpecialPart(desk, onGo)
    }
    if (hands.lines.size > 1) PanelRow(EditorTool(AppIcons.Layers, "الأسطر المقصودة", value = onlyWords(ask.only), opens = ToolOpens.PANEL, panel = TagPage.HYDRA_ONLY)) { onGo(TagPage.HYDRA_ONLY) }
}

private fun onlyWords(o: Hydra.Only): String {
    val said = listOfNotNull(o.layer?.let { "الطبقة $it" }, o.style?.let(Words::apart), o.actor?.let(Words::apart), o.effect?.let(Words::apart), o.text.takeIf { it.isNotEmpty() }?.let { "«" + Words.apart(it) + "»" })
    return if (said.isEmpty()) "كل المحددة" else (if (o.except) "ما عدا " else "") + said.joinToString("، ")
}

/** The tools the tags are chosen with, and those chosen. */
@Composable
private fun Tray(desk: HydraDesk, onGo: (Any) -> Unit) {
    val hands = desk.hands; val laid = hands.laid; val t = desk.ask.tags; val own = desk.way == HydraWay.TAGS
    val tools = if (own) TRAY + Triple(AppIcons.Layers, "السطر", TagPage.HYDRA_LINE) else TRAY
    val names = rememberLabels(remember { TRAY.map { it.second } + "السطر" }, 12.sp, FontWeight.Medium)
    val used = laid.map { TagPage.of(it.name) }.toSet() + (if (own && (t.flags.isNotEmpty() || t.align != null || t.fade != null || t.oneRow)) setOf(TagPage.HYDRA_LINE) else emptySet())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((icon, name, to) in tools) { val at: Any = if (to == TagPage.HYDRA_LINE) to else InTray(to); TagTool(icon, name, names, on = null, marked = to in used, to = at) { onGo(at) } }
    }
    val chips = laid.map { x -> AssWords.say(x) to { hands.laid = hands.laid - x } } + (if (!own) emptyList() else listOfNotNull(
        t.flags.takeIf { it.isNotEmpty() }?.let { f -> AssWords.Said(AppIcons.Bold, listOf('b' to "عريض", 'i' to "مائل", 'u' to "تسطير", 's' to "يتوسطه خط").filter { it.first in f }.joinToString("، ") { it.second }) to { desk.ask = desk.ask.copy(tags = t.copy(flags = emptySet())) } },
        t.align?.let { a -> AssWords.Said(AppIcons.Place, "المحاذاة", AssWords.ALIGN[a - 1]) to { desk.ask = desk.ask.copy(tags = t.copy(align = null)) } },
        t.fade?.let { (a, b) -> AssWords.Said(AppIcons.Fade, "التلاشي", "${AssWords.number(a)} / ${AssWords.number(b)} م.ث") to { desk.ask = desk.ask.copy(tags = t.copy(fade = null)) } },
        if (t.oneRow) AssWords.Said(AppIcons.TwoLines, "بلا التفاف") to { desk.ask = desk.ask.copy(tags = t.copy(oneRow = false)) } else null
    )) + listOfNotNull(t.more.takeIf { it.length > 1 }?.let { m -> AssWords.Said(AppIcons.Braces, Words.ltr(m.take(28))) to { desk.ask = desk.ask.copy(tags = t.copy(more = "")) } })
    if (chips.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((s, gone) in chips) Chip(s, gone) }
    else ToolNote("اختر الوسوم وقيمها من هذه الأدوات.")
}

@Composable
private fun Chip(said: AssWords.Said, onRemove: () -> Unit) {
    val ink = LocalContentColor.current; val scheme = MaterialTheme.colorScheme
    Row(Modifier.height(32.dp).drawBehind { drawRoundRect(scheme.primary.copy(alpha = 0.12f), cornerRadius = CornerRadius(size.height / 2f)) }.padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (said.color != null) Box(Modifier.size(14.dp).drawBehind { drop(said.color, center, 7.dp.toPx(), ink.copy(alpha = 0.4f)) }) else Icon(said.icon, null, Modifier.size(15.dp), tint = scheme.primary)
        Spacer(Modifier.width(6.dp))
        Label(said.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        if (said.value != null) { Spacer(Modifier.width(5.dp)); Text(said.value, fontSize = 12.5.sp, lineHeight = 20.sp, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false) }
        Box(Modifier.size(30.dp, 32.dp).tapped("حذف ${said.title}", 16.dp) { onRemove() }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant) }
    }
}

/** Each line's values are more than those of the one before. */
@Composable
private fun More(desk: HydraDesk) {
    if (desk.hands.lines.size > 1) RulerRow("الزيادة مع كل سطر", null, desk.ask.add, 0.5, -1000.0..1000.0, {}, { v -> desk.ask = desk.ask.copy(add = v) }, rest = 0.0, wide = 104.dp)
}

@Composable
private fun ChangePart(desk: HydraDesk, film: ToolFilm?, onGo: (Any) -> Unit) {
    val hands = desk.hands; val ask = desk.ask; val e = hands.first ?: return
    val long = (e.endMs - e.startMs).toInt().coerceAtLeast(1)
    // (told from the line's end, they are drawn where they are in this line)
    fun at(t: Double) = if (ask.fromEnd) long - t.toInt() else t.toInt()
    val always = ask.t1 == 0.0 && ask.t2 == 0.0 && !ask.fromEnd
    val a = if (always) 0 else at(ask.t1).coerceIn(0, long); val b = if (always) long else at(ask.t2).coerceIn(a, long)
    val many = hands.lines.size > 1
    if (ask.mode == Hydra.Mode.NORMAL || ask.mode == Hydra.Mode.BLOCKS) {
        fun put(from: Int, to: Int) {
            val x = from.coerceIn(0, long); val y = to.coerceIn(x, long)
            desk.ask = if (ask.fromEnd) ask.copy(t1 = (long - x).toDouble(), t2 = (long - y).toDouble()) else if (x <= 0 && y >= long) ask.copy(t1 = 0.0, t2 = 0.0) else ask.copy(t1 = x.toDouble(), t2 = y.toDouble())
        }
        LineSpan(SpanShape.CHANGES, long, a, b, "البداية" to "النهاية", a to b, {}, ::put, ::put, film = { film?.let { ((hands.ed.playheadMs ?: 0L) - e.startMs).toInt() } }, accel = ask.accel)
        Column(Modifier.fillMaxWidth()) {
            RulerRow("التسارع", null, ask.accel, 0.05, 0.05..20.0, {}, { v -> desk.ask = ask.copy(accel = v) }, rest = 1.0, major = 20, wide = 104.dp)
            if (many || ask.mode == Hydra.Mode.BLOCKS) RulerRow(if (ask.mode == Hydra.Mode.BLOCKS) "تأخير كل وسم (م.ث)" else "تأخير كل سطر (م.ث)", null, ask.shift, 10.0, -10_000.0..10_000.0, {}, { v -> desk.ask = ask.copy(shift = v) }, rest = 0.0, places = 0, wide = 104.dp)
        }
        if (many) SwitchRow("الحساب من نهاية السطر", "ينتهي التحوّل في كل سطر قبل نهايته بالمدة نفسها", ask.fromEnd) { on -> desk.ask = if (on) ask.copy(fromEnd = true, t1 = (long - a).toDouble(), t2 = (long - b).toDouble()) else ask.copy(fromEnd = false, t1 = if (a == 0 && b == long) 0.0 else a.toDouble(), t2 = if (a == 0 && b == long) 0.0 else b.toDouble()) }
    }
    Label("يُضاف إلى", Modifier.padding(start = 6.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    Segmented(listOf(Hydra.Mode.NORMAL to "تحوّل جديد", Hydra.Mode.FIRST to "أول تحوّل", Hydra.Mode.ALL to "كل تحوّل", Hydra.Mode.BLOCKS to "كل الوسوم"), ask.mode, small = true) { desk.ask = ask.copy(mode = it) }
    SwitchRow("قيم نسبية", "تُضاف القيم إلى قيم السطر، ولا تحلّ محلها", ask.relative) { desk.ask = ask.copy(relative = it) }
    Column(Modifier.fillMaxWidth()) {
        if (ask.mode == Hydra.Mode.NORMAL) PanelRow(EditorTool(AppIcons.Place, "موضع الوسوم", value = HydraWords.place(if (ask.place == Hydra.Place.MARK) ask.place else Hydra.Place.START).title, opens = ToolOpens.PANEL, panel = TagPage.HYDRA_PLACE)) { onGo(TagPage.HYDRA_PLACE) }
        More(desk)
    }
}

@Composable
private fun GradientPart(desk: HydraDesk) {
    val hands = desk.hands; val ask = desk.ask; val kind = ask.gradient; val stripes = kind == Hydra.Gradient.VERTICAL || kind == Hydra.Gradient.HORIZONTAL
    Segmented(listOf(Hydra.Gradient.LETTERS to "الحروف", Hydra.Gradient.LINES to "الأسطر", Hydra.Gradient.VERTICAL to "عمودي", Hydra.Gradient.HORIZONTAL to "أفقي"), kind, small = true) { desk.ask = ask.copy(gradient = it) }
    val colors = hands.laid.any { it.name in COLORS }; val turns = hands.laid.any { it.name in TURNS }; val letters = remember(hands.line) { Hydra.lettersOf(Hydra.nobrea(hands.first?.text ?: "")).size }
    Column(Modifier.fillMaxWidth()) {
        if (stripes) RulerRow("سماكة الشريحة", null, ask.stripe, 0.5, 0.5..200.0, {}, { v -> desk.ask = ask.copy(stripe = v) }, rest = 2.0, places = 1, wide = 104.dp)
        if (kind == Hydra.Gradient.LETTERS) RulerRow("حروف كل خطوة", null, ask.letters.toDouble(), 1.0, 1.0..50.0, {}, { v -> desk.ask = ask.copy(letters = v.toInt()) }, rest = 1.0, places = 0, wide = 104.dp)
        RulerRow("التسارع", null, ask.accel, 0.05, 0.05..20.0, {}, { v -> desk.ask = ask.copy(accel = v) }, rest = 1.0, major = 20, wide = 104.dp)
    }
    SwitchRow("متناظر", "تبلغ القيم أقصاها في الوسط، ثم تعود كما بدأت", ask.centred) { desk.ask = ask.copy(centred = it) }
    if (ask.centred && kind == Hydra.Gradient.LETTERS && letters > 2) RulerRow("موضع الوسط", null, (ask.middle ?: ((letters / ask.letters + 1) / 2)).toDouble(), 1.0, 1.0..(letters / ask.letters).coerceAtLeast(2).toDouble(), {}, { v -> desk.ask = ask.copy(middle = v.toInt()) }, rest = ((letters / ask.letters + 1) / 2).toDouble(), places = 0, wide = 104.dp) { desk.ask = ask.copy(middle = null) }
    if (colors) SwitchRow("المرور بدرجات اللون (HSL)", "بين لونين متباعدين تمر الألوان التي بينهما", ask.hue) { desk.ask = ask.copy(hue = it) }
    if (turns || colors && ask.hue) SwitchRow("أقصر طريق", if (turns) "بين زاويتين أو لونين من الجهة الأقرب" else "بين لونين من الجهة الأقرب", ask.shorter) { desk.ask = ask.copy(shorter = it) }
    if (kind == Hydra.Gradient.LINES) SwitchRow("النهاية من السطر الأخير", "قيم آخر سطر محدد بدل القيم المختارة", ask.last) { desk.ask = ask.copy(last = it) }
    if (stripes) ToolNote(if (AssLine.clip(hands.line)?.drawing == null && AssLine.clip(hands.line) != null) "تُقسَّم مساحة اقتصاص السطر إلى شرائح، كل شريحة سطر." else "تُقسَّم مساحة النص إلى شرائح، كل شريحة سطر. ولمساحة غيرها اضبط الاقتصاص أولًا.")
}
private val COLORS = setOf("c", "1c", "2c", "3c", "4c"); private val TURNS = setOf("frz", "frx", "fry")

@Composable
private fun SpecialPart(desk: HydraDesk, onGo: (Any) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    for ((title, those) in HydraWords.SPECIAL) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(title, Modifier.padding(start = 6.dp, top = 2.dp, bottom = 1.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
        for (s in those) {
            val on = desk.special == s; val w = HydraWords.say(s)
            PanelChoice(w.title, w.note, on) { desk.special = if (on) null else s; desk.hands.drawn = emptyList() }
            if (on) Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (s) {
                    Hydra.Special.BACK_AND_FORTH -> { Tray(desk, onGo); RulerRow("مدة كل اتجاه (م.ث)", null, desk.turn, 10.0, 20.0..60_000.0, {}, { desk.turn = it }, rest = 500.0, places = 0, wide = 104.dp) }
                    Hydra.Special.STRIKEOUT -> Tray(desk, onGo)
                    Hydra.Special.THREE -> Column {
                        RulerRow("الجزء الأول (م.ث)", null, desk.first, 10.0, 0.0..600_000.0, {}, { desk.first = it }, rest = 300.0, places = 0, wide = 104.dp)
                        RulerRow("الجزء الأخير (م.ث)", null, desk.last, 10.0, 0.0..600_000.0, {}, { desk.last = it }, rest = 300.0, places = 0, wide = 104.dp)
                    }
                    else -> {}
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- where in the line

@Composable
internal fun HydraPlacePage(desk: HydraDesk) {
    val hands = desk.hands; val ask = desk.ask; val change = desk.way == HydraWay.CHANGE
    val text = hands.lines.asSequence().mapNotNull { hands.ed.cues.getOrNull(it)?.e?.text }
    val all = if (change) listOf(Hydra.Place.START, Hydra.Place.MARK) else Hydra.Place.entries.filter { p ->
        // (marks that some scripts carry are spoken of only where there are any)
        when (p) { Hydra.Place.BELL -> text.any { "{•}" in it }; Hydra.Place.WAVE -> text.any { "{~}" in it }; Hydra.Place.BREAK -> text.any { "\\N" in it }; else -> true }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (p in ORDER.filter { it in all }) {
            val on = if (change && ask.place != Hydra.Place.MARK) p == Hydra.Place.START else ask.place == p; val w = HydraWords.place(p)
            PanelChoice(w.title, w.note, on) { if (!on) desk.ask = ask.copy(place = p, at = if (p == Hydra.Place.POSITION) "1" else "") }
            if (on) Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (p) {
                    Hydra.Place.SHARE -> Segmented(PARTS, PARTS.minByOrNull { kotlin.math.abs(it.first - ask.share) }!!.first, small = true) { desk.ask = ask.copy(share = it) }
                    Hydra.Place.POSITION -> RulerRow("عدد الحروف", null, ask.at.toDoubleOrNull() ?: 1.0, 1.0, -500.0..500.0, {}, { v -> desk.ask = ask.copy(at = v.toInt().toString()) }, rest = 1.0, places = 0, wide = 104.dp)
                    Hydra.Place.SECTION -> HydraField(ask.at, "الكلمة أو العبارة") { desk.ask = ask.copy(at = it) }
                    Hydra.Place.PATTERN -> HydraField(ask.at.let { if (it.startsWith("*") && it.count { c -> c == '*' } == 1) it.drop(1) else it }, "الكلمة أو العبارة") { v -> desk.ask = ask.copy(at = if (v.isEmpty() || '*' in v) v else "*$v") }
                    Hydra.Place.MARK -> PlaceInLine(hands, ask.at) { desk.ask = ask.copy(at = it) }
                    else -> {}
                }
            }
        }
    }
}
private val ORDER = listOf(Hydra.Place.START, Hydra.Place.EVERY_LETTER, Hydra.Place.EVERY_WORD, Hydra.Place.SECTION, Hydra.Place.PATTERN, Hydra.Place.MARK, Hydra.Place.SHARE, Hydra.Place.POSITION, Hydra.Place.BEFORE_LAST, Hydra.Place.BREAK, Hydra.Place.BELL, Hydra.Place.WAVE)
private val PARTS = listOf(0.125 to "⅛", 0.25 to "¼", 0.375 to "⅜", 0.5 to "½", 0.625 to "⅝", 0.75 to "¾", 0.875 to "⅞")

/** The first line's words, and the place among their letters that is touched. */
@Composable
private fun PlaceInLine(hands: LineHands, at: String, onPlace: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme; val ink = LocalContentColor.current
    val words = remember(hands.first?.text) { Hydra.nobrea(hands.first?.text ?: "") }
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    val star = at.indexOf('*').takeIf { at.replace("*", "") == words }
    Text(
        words, Modifier.fillMaxWidth().drawBehind {
            drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(15.dp.toPx()))
        }.padding(horizontal = 13.dp, vertical = 12.dp).semantics { contentDescription = "موضع في نص السطر" }
            .pointerInput(words) { detectTapGestures { p -> laid?.let { l -> val k = l.getOffsetForPosition(p).coerceIn(0, words.length); onPlace(words.substring(0, k) + "*" + words.substring(k)) } } }
            .drawBehind { val l = laid; if (l != null && star != null) { val c = l.getCursorRect(star.coerceAtMost(l.layoutInput.text.length)); drawLine(scheme.primary, Offset(c.left, c.top + 1.dp.toPx()), Offset(c.left, c.bottom - 1.dp.toPx()), 2.4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) } },
        onTextLayout = { laid = it }, fontSize = 17.sp, lineHeight = 26.sp, textAlign = TextAlign.Center, style = TextStyle(textDirection = TextDirection.Content)
    )
    ToolNote("المس المكان الذي توضع فيه الوسوم.")
}

@Composable
private fun HydraField(text: String, name: String, ltr: Boolean = false, onText: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme; val ink = LocalContentColor.current
    var on by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalLayoutDirection provides if (ltr) LayoutDirection.Ltr else LocalLayoutDirection.current) { BasicTextField(
        text, { onText(it.replace("\n", "")) }, Modifier.fillMaxWidth().heightIn(min = 44.dp).onFocusChanged { on = it.isFocused }.semantics { contentDescription = name },
        textStyle = fieldStyle(TextStyle(color = ink, fontSize = 15.sp, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content)),
        singleLine = true, cursorBrush = SolidColor(scheme.primary), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
        decorationBox = { inner ->
            Box(Modifier.drawBehind {
                drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(15.dp.toPx()))
                if (on) drawRoundRect(scheme.primary, cornerRadius = CornerRadius(15.dp.toPx()), style = Stroke(1.6.dp.toPx()))
            }.padding(horizontal = 13.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Text(name, fontSize = 14.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis); inner() }
        }
    ) }
}

// ---------------------------------------------------------------------------- what is of the whole line, and the lines meant

@Composable
internal fun HydraLinePage(desk: HydraDesk) {
    val ask = desk.ask; val t = ask.tags; fun set(n: Hydra.Tags) { desk.ask = ask.copy(tags = n) }
    val names = rememberLabels(remember { FLAGS.map { it.second } }, 12.sp, FontWeight.Medium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((icon, name, f) in FLAGS) TagTool(icon, name, names, on = f in t.flags, high = 54.dp) { set(t.copy(flags = if (f in t.flags) t.flags - f else t.flags + f)) } }
    ToolNote("يُعكس كل منها في السطر: ما كان عريضًا يصبح عاديًا، والعادي عريضًا.")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AlignGrid(t.align) { n -> set(t.copy(align = if (t.align == n) null else n)) }
        Column(Modifier.weight(1f)) { Label("المحاذاة", fontSize = 13.sp, fontWeight = FontWeight.Medium); Text(t.align?.let { AssWords.ALIGN[it - 1] } ?: "كما هي في السطر", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    val f = t.fade ?: (0.0 to 0.0)
    fun fade(a: Double, b: Double) = set(t.copy(fade = if (a == 0.0 && b == 0.0) null else a to b))
    Column(Modifier.fillMaxWidth()) {
        RulerRow("الظهور (م.ث)", null, f.first, 10.0, 0.0..60_000.0, {}, { fade(it, f.second) }, rest = 0.0, places = 0, wide = 104.dp)
        RulerRow("الاختفاء (م.ث)", null, f.second, 10.0, 0.0..60_000.0, {}, { fade(f.first, it) }, rest = 0.0, places = 0, wide = 104.dp)
    }
    if (desk.hands.lines.size > 1) SwitchRow("تلاشٍ واحد للأسطر كلها", "الظهور في أول سطر، والاختفاء في آخر سطر", t.fadeAll) { set(t.copy(fadeAll = it)) }
    SwitchRow("بلا التفاف", "لا ينقسم السطر الطويل إلى صفين", t.oneRow) { set(t.copy(oneRow = it)) }
    Label("وسوم أخرى", Modifier.padding(start = 6.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    HydraField(t.more, Words.ltr("\\org(640,360)"), ltr = true) { set(t.copy(more = it)) }
}
private val FLAGS = listOf(Triple(AppIcons.Bold, "عريض", 'b'), Triple(AppIcons.Italic, "مائل", 'i'), Triple(AppIcons.Underline, "تسطير", 'u'), Triple(AppIcons.Strikeout, "يتوسطه خط", 's'))

@Composable
internal fun HydraOnlyPage(desk: HydraDesk) {
    val hands = desk.hands; val o = desk.ask.only; fun set(n: Hydra.Only) { desk.ask = desk.ask.copy(only = n) }
    val lines = hands.lines.mapNotNull { hands.ed.cues.getOrNull(it)?.e }
    @Composable fun <T> part(title: String, all: List<T>, at: T?, say: (T) -> String, pick: (T?) -> Unit) {
        // (one of a kind is no choice)
        if (all.size < 2 && at == null) return
        Label(title, Modifier.padding(start = 6.dp, top = 2.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pick("الكل", at == null) { pick(null) }
            for (x in all) Pick(say(x), x == at) { pick(if (x == at) null else x) }
        }
    }
    part("الطبقة", lines.map { it.info?.layer ?: 0 }.distinct().sorted(), o.layer, { "$it" }) { set(o.copy(layer = it)) }
    part("النمط", lines.map { hands.ed.styleName(it) }.distinct(), o.style, Words::apart) { set(o.copy(style = it)) }
    part("الشخصية", lines.map { it.info?.actor ?: "" }.distinct(), o.actor, { if (it.isEmpty()) "بلا اسم" else Words.apart(it) }) { set(o.copy(actor = it)) }
    part("التأثير", lines.map { it.info?.effect ?: "" }.distinct(), o.effect, { if (it.isEmpty()) "بلا تأثير" else Words.apart(it) }) { set(o.copy(effect = it)) }
    Label("النص", Modifier.padding(start = 6.dp, top = 2.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    HydraField(o.text, "كلام في السطر أو وسم فيه") { set(o.copy(text = it)) }
    SwitchRow("ما عدا هذه", "كل المحددة إلا ما تنطبق عليه الشروط", o.except) { set(o.copy(except = it)) }
}

@Composable
private fun Pick(name: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.height(34.dp).tapped(name, 17.dp, restLight = if (on) 0f else 0.055f, onClick = onClick).drawBehind { if (on) drawRoundRect(scheme.primary.copy(alpha = 0.18f), cornerRadius = CornerRadius(17.dp.toPx())) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(name, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.primary else LocalContentColor.current, maxLines = 1, softWrap = false)
    }
}

// ---------------------------------------------------------------------------- the touch that does it

@Composable
internal fun HydraFoot(vm: MainViewModel, desk: HydraDesk) {
    val m = desk.made; val granted = desk.isDone; val scheme = MaterialTheme.colorScheme
    val n = desk.wish?.ids?.size ?: desk.hands.lines.size
    val said = when {
        granted -> null
        m?.why != null -> m.why
        m?.picked != null -> "المتداخلة: ${Words.lines(m.picked.size)}"
        m != null && m.count > m.changed -> "${Words.lines(m.changed)} ← ${Words.lines(m.count)}"
        m != null && m.changed > 0 -> if (n == 1) "السطر المفتوح" else "${Words.ofLines(m.changed)} من المحددة"
        else -> null
    }
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(said ?: "", Modifier.weight(1f), fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (m?.why != null) Amber.ink else scheme.onSurfaceVariant)
        LiquidButton(onClick = { desk.grant()?.let { vm.message = it } }, enabled = !granted && m != null && (m.by.isNotEmpty() || !m.picked.isNullOrEmpty()), material = GlassMaterial.Tinted, minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 26.dp, vertical = 6.dp)) {
            Label(if (granted) "طُبّق" else if (m?.picked != null) "تحديد" else "تطبيق")
        }
    }
}

/** What HYDRA would make is there to be seen for as long as its pages are open. */
@Composable
internal fun HydraWorks(vm: MainViewModel, desk: HydraDesk, there: Boolean) {
    LaunchedEffect(desk, there) { if (there) try { desk.works(vm.fonts) } finally { desk.rests() } else desk.rests() }
    val strokes = if (there && desk.way == HydraWay.SPECIAL) desk.special?.strokes else null
    SideEffect { if (strokes != null) desk.hands.strokes = strokes }
}
