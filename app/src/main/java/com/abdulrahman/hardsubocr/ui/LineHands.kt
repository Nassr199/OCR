package com.abdulrahman.hardsubocr.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.abdulrahman.hardsubocr.core.AssChange
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.AssMove
import com.abdulrahman.hardsubocr.core.AssPoint
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.Look
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.TagLine
import java.util.Locale

// ============================================================================ what is done to the look of a line (3.0.59)

/** What a finger on the picture does: nothing of this; it places the open line, turns it, clips it, takes a colour from the film, or (3.0.63) draws a stroke there: which way, how far. */
internal enum class OnPicture { NOTHING, PLACE, TURN, CLIP, PICK, DRAW }

/**
 * The lines whose tags are being set, and the letters among them: the open line, or the ones picked. The bar under a line's text,
 * the tools of the tags and the finger on the picture all work through this one.
 */
@Stable
internal class LineHands private constructor(
    val ed: SubtitleEditor, /** What the letters of that one come to at the end of its change is what these set. */ private val of: LineHands?,
    /** 3.0.63: what these set goes into no line: it is laid by ([laid]), for HYDRA to put where it is told to. */ private val lays: Boolean = false
) {
    constructor(ed: SubtitleEditor) : this(ed, null)

    /** What both kinds of hands know. */
    private class Known {
        var on by mutableStateOf(OnPicture.NOTHING)
        var leans by mutableStateOf(false)
        var picks: ((Int) -> Unit)? = null
        var letters by mutableStateOf<IntRange?>(null)
        var wholes by mutableIntStateOf(0)
        var which by mutableIntStateOf(0)
        var draft by mutableStateOf(NEW)
        var laid by mutableStateOf<List<AssTag>>(emptyList())
        var drawn by mutableStateOf<List<AssPoint>>(emptyList())
        var strokes by mutableIntStateOf(1)
        /** One movement of a finger: all that is changed with it is one step to undo. */
        var hold = Any()
        /** Where each line meant was as the finger came down. */
        var were: Map<Int, Pair<AssPoint, AssMove?>> = emptyMap()
    }
    private val known: Known = of?.known ?: Known()

    /** What the tool that is open does on the picture. */
    var on: OnPicture by known::on
    /** The tool of the turning leans the line in depth rather than turning it on the picture. */
    var leans: Boolean by known::leans
    /** A colour taken from the film goes here. */
    var picks: ((Int) -> Unit)? by known::picks

    /** The letters chosen in the open line's field, by their places in its words; null: all of it. */
    var letters: IntRange? by known::letters
    /** Counts how often the choice of letters was let go from outside the field: the field lets it go too. */
    val wholes: Int get() = known.wholes
    fun wholeLine() { letters = null; known.wholes++ }

    // ---------------------------------------------------------------- a change, and what is set at its end

    /** The same hands on what the letters come to at the end of the change [which], rather than on what they are. */
    val end: LineHands by lazy(LazyThreadSafetyMode.NONE) { if (of != null) this else LineHands(ed, this) }
    /** 3.0.63: the same hands on the tags that are laid by. */
    val tray: LineHands by lazy(LazyThreadSafetyMode.NONE) { if (lays) this else LineHands(ed, of ?: this, lays = true) }
    var laid: List<AssTag> by known::laid
    /** The strokes drawn on the picture, from and to, in the script's own measure; and how many of them there are to be. */
    var drawn: List<AssPoint> by known::drawn
    var strokes: Int by known::strokes
    /** The change shown, by its number in the line; the one after the last: one that is not written yet. */
    var which: Int by known::which
    val changes: List<TagLine.Change> by derivedStateOf { line.changes() }
    val change: AssChange get() = changes.getOrNull(which)?.what ?: known.draft
    fun startsChange(n: Int) { which = n; known.draft = NEW }

    /** The change shown made anew, in every line meant; it is in them only while it changes something. */
    fun changed(held: Boolean, f: (AssChange) -> AssChange) {
        val n = which
        val now = f(change)
        // (when it begins and ends is kept, though there is nothing to write yet, or no more)
        known.draft = now.copy(tags = emptyList())
        if (n >= changes.size && now.tags.isEmpty()) return
        val first = lines.firstOrNull()
        var to = n
        ed.retag(lines, if (held) hold else null) { k, l, e ->
            val s = ed.styleOf(e); val r = range(l.plain.length)
            val all = l.changes()
            if (k == first && n >= all.size) to = all.count { it.place <= r.first }
            AssLine.inOrder(l, l.change(n, r.first, r.last + 1, f(all.getOrNull(n)?.what ?: now.copy(tags = emptyList())), s, ::named), s)
        }
        which = to
    }
    /** Without the change shown. */
    fun unchanged() {
        val n = which
        if (n < changes.size) ed.retag(lines) { _, l, e -> val s = ed.styleOf(e); val r = range(l.plain.length); AssLine.inOrder(l, l.change(n, r.first, r.last + 1, null, s, ::named), s) }
        startsChange((n - 1).coerceAtLeast(0))
    }

    /** How the letters look at the end of the change shown, those before it done; [before]: as it begins. */
    private fun atEnd(l: TagLine, s: AssStyle, before: Boolean = false): Look {
        if (lays) return withLaid(l, s, before)
        val all = l.changes()
        val look = l.look(all.getOrNull(which)?.place ?: range(l.plain.length).first.coerceAtLeast(0), s, ::named)
        for (k in 0..minOf(which, all.lastIndex)) if (!before || k != which) all[k].what.tags.forEach(look::take)
        return look
    }

    val lines: List<Int> by derivedStateOf {
        if (ed.marking) ed.marked.toHashSet().let { ids -> ed.cues.indices.filter { ed.cues[it].id in ids } } else listOfNotNull(ed.selected?.takeIf { it in ed.cues.indices })
    }
    val first: SubEntry? get() = lines.firstOrNull()?.let { ed.cues.getOrNull(it)?.e }
    val style: AssStyle get() = first?.let(ed::styleOf) ?: AssStyle()
    val line: TagLine by derivedStateOf { TagLine.parse(first?.text ?: "") }
    fun named(name: String): AssStyle? = ed.head?.styles?.lastOrNull { it.name == name }

    /** The letters meant in a line of so many: the chosen ones of the open line, or all. */
    private fun range(n: Int): IntRange = letters?.takeIf { !ed.marking && !it.isEmpty() && it.first < n && it.last < n } ?: (0 until n)
    val chosen: Boolean get() = !ed.marking && letters?.let { !it.isEmpty() && it.last < line.plain.length } == true
    /** The words of the letters chosen. */
    val words: String? get() = letters?.takeIf { chosen }?.let { line.plain.substring(it.first, it.last + 1) }

    /** How the first of the letters meant looks. */
    val look: Look by derivedStateOf { if (of != null) atEnd(line, style) else line.look(range(line.plain.length).first.coerceAtLeast(0), style, ::named) }
    /** How the first letters of a line look with what is laid by. */
    private fun withLaid(l: TagLine, s: AssStyle, none: Boolean = false): Look = l.look(0, s, ::named).also { if (!none) laid.forEach(it::take) }
    /** How it looks as the film is at [ms] from the line's beginning. */
    fun lookAt(ms: Int?): Look = if (ms == null || changes.isEmpty()) look else first?.let { e -> line.lookAt(range(line.plain.length).first.coerceAtLeast(0), style, ms, (e.endMs - e.startMs).toInt(), ::named) } ?: look

    /** What everything is over all the letters meant, in all the lines meant; NaN: not the same everywhere. */
    private class Sum(val v: DoubleArray, val font: String?)
    private val sum: Sum by derivedStateOf {
        val all = AssProp.entries
        var v: DoubleArray? = null
        var font: String? = null
        var fonts = true
        for (k in lines) {
            val e = ed.cues.getOrNull(k)?.e ?: continue
            val l = TagLine.parse(e.text); val s = ed.styleOf(e)
            val r = range(l.plain.length)
            for (at in if (of != null) listOf(r.first) else listOf(r.first) + l.places.filter { it in r.first + 1..r.last }) {
                val look = if (of != null) atEnd(l, s) else l.look(at, s, ::named)
                val was = v
                if (was == null) { v = DoubleArray(all.size) { look[all[it]] }; font = look.font }
                else { for (p in all) if (was[p.ordinal] != look[p]) was[p.ordinal] = Double.NaN; if (font != look.font) fonts = false }
            }
        }
        Sum(v ?: DoubleArray(all.size) { look[all[it]] }, if (fonts) font ?: look.font else null)
    }
    /** What [p] is; null: not the same everywhere. */
    fun over(p: AssProp): Double? = sum.v[p.ordinal].takeIf { !it.isNaN() }
    val font: String? get() = sum.font
    /** The colour [k] (0 to 3) with its alpha; null: not one. */
    fun colorOver(k: Int): Int? { val c = over(AssProp.COLORS[k]); val a = over(AssProp.ALPHAS[k]); return if (c == null || a == null) null else AssColor.withAlpha(c.toInt(), a.toInt()) }

    private var hold: Any by known::hold
    val key: Any get() = hold
    private var were: Map<Int, Pair<AssPoint, AssMove?>> by known::were
    fun holds() {
        hold = Any()
        were = lines.mapNotNull { k -> ed.cues.getOrNull(k)?.e?.let { e -> val l = TagLine.parse(e.text); k to (AssLine.anchor(l, ed.styleOf(e), e.info, ed.playRes) to AssLine.move(l)) } }.toMap()
    }

    /** What is done to the letters of each line meant; tags that come among those of an Arabic line leave its words in their order. */
    private fun letters(held: Boolean, f: (TagLine, IntRange, AssStyle) -> TagLine) = ed.retag(lines, if (held) hold else null) { _, l, e ->
        val s = ed.styleOf(e)
        AssLine.inOrder(l, f(l, range(l.plain.length), s), s)
    }
    fun set(props: List<AssProp>, tags: List<AssTag>, held: Boolean = false) {
        if (lays) laid = laid.with(props, tags) else if (of != null) changed(held) { it.copy(tags = it.tags.with(props, tags)) } else letters(held) { l, r, s -> l.set(r.first, r.last + 1, props, tags, s, ::named) }
    }
    /** What of a change's tags sets [props] and nothing else, made [now], where the first of it was. */
    private fun List<AssTag>.with(props: List<AssProp>, now: List<AssTag>): List<AssTag> {
        fun mine(t: AssTag) = AssProp.of(t.name).let { it.isNotEmpty() && props.containsAll(it) }
        val k = indexOfFirst(::mine)
        return if (k < 0) this + now else take(k) + now + drop(k).filterNot(::mine)
    }
    fun flag(p: AssProp) = set(listOf(p), listOf(TagLine.flag(p, over(p).let { it == null || it == 0.0 })))
    fun number(p: AssProp, v: Double, held: Boolean) = set(listOf(p), listOf(TagLine.tag(p.tag, v)), held)
    fun font(name: String) = set(listOf(AssProp.FONT), listOf(AssTag("fn", name)))
    /** The colour [k] (0 to 3) with its alpha. */
    fun color(k: Int, c: Int, held: Boolean) {
        val color = AssProp.COLORS[k]; val alpha = AssProp.ALPHAS[k]
        val other = over(color).let { it == null || c and 0xFFFFFF != it.toInt() }; val thin = over(alpha).let { it == null || AssColor.alpha(c) != it.toInt() }
        fun List<AssTag>.colored(): List<AssTag> {
            var t = this
            if (other) t = t.with(listOf(color), listOf(TagLine.color(color, c)))
            if (thin) t = t.with(listOf(alpha), listOf(TagLine.alpha(alpha, AssColor.alpha(c))))
            return t
        }
        if (lays) laid = laid.colored() else if (of != null) changed(held) { x -> x.copy(tags = x.tags.colored()) } else letters(held) { l, r, s ->
            var t = l
            if (other) t = t.set(r.first, r.last + 1, listOf(color), listOf(TagLine.color(color, c)), s, ::named)
            if (thin) t = t.set(r.first, r.last + 1, listOf(alpha), listOf(TagLine.alpha(alpha, AssColor.alpha(c))), s, ::named)
            t
        }
    }
    /** [props] as the style of each line has them; of a change: not changed. */
    fun asStyle(props: List<AssProp>) {
        if (lays) laid = laid.with(props, emptyList()) else if (of != null) changed(false) { it.copy(tags = it.tags.with(props, emptyList())) } else letters(false) { l, r, s ->
            val plain = Look(s)
            l.set(r.first, r.last + 1, props, props.map { TagLine.write(it, plain) }, s, ::named)
        }
    }
    /** What [p] is without being set: in the style of the first line, or before the change. */
    fun rest(p: AssProp): Double = (if (of != null) atEnd(line, style, before = true) else Look(style))[p]

    /** Something of the whole line. */
    fun whole(held: Boolean = false, f: (TagLine, SubEntry) -> TagLine) = ed.retag(lines, if (held) hold else null) { _, l, e -> f(l, e) }
    /**
     * Every line meant, or the part [part] of its way (0 all of it, 1 its beginning, 2 its end), [x] and [y] from where it was as the
     * finger came down; a line that comes back to where it lies by itself is told no place.
     */
    fun moved(x: Double, y: Double, part: Int, neat: (Double) -> Double) = ed.retag(lines, hold) { k, l, e ->
        val (at, way) = were[k] ?: return@retag l
        fun gone(p: AssPoint) = AssPoint(neat(p.x + x), neat(p.y + y))
        if (way == null) {
            val to = gone(at); val own = AssLine.usual(l, ed.styleOf(e), e.info, ed.playRes)
            AssLine.place(l, if (neat(own.x) == to.x && neat(own.y) == to.y) null else to)
        } else AssLine.moves(l, way.copy(from = if (part == 2) way.from else gone(way.from), to = if (part == 1) way.to else gone(way.to)))
    }

    fun anchor(): AssPoint? = first?.let { AssLine.anchor(line, style, it.info, ed.playRes) }
    fun bare() = letters(false) { l, r, s -> if (chosen) l.bareOver(r, s, ::named) else l.bare() }
    val hasTags: Boolean by derivedStateOf { lines.any { k -> ed.cues.getOrNull(k)?.e?.text?.let { "{" in it && TagLine.parse(it).hasTags } == true } }
}

/** All the time the line is there, evenly. */
private val NEW = AssChange(0, 0, 1.0, emptyList())

/** A tag as it is said to a person: what it is called, what it is set to, and its sign. */
internal object AssWords {
    val ALIGN = listOf("أسفل اليسار", "أسفل الوسط", "أسفل اليمين", "وسط اليسار", "الوسط", "وسط اليمين", "أعلى اليسار", "أعلى الوسط", "أعلى اليمين")
    val COLORS = listOf("الأساسي", "الثانوي", "الحد", "الظل")
    val COLORS_WHOLE = listOf("اللون الأساسي", "اللون الثانوي", "لون الحد", "لون الظل")

    fun number(d: Double, places: Int = 2): String = AssStyle.short(d, places)
    fun percent(alpha: Int): Int = Math.round(alpha * 100 / 255f)

    class Said(val icon: ImageVector, val title: String, val value: String? = null, /** 0xAABBGGRR. */ val color: Int? = null)

    fun say(t: AssTag): Said {
        val a = t.arg(0)
        fun n(unit: String = "") = t.num(0)?.let { Words.ltr(number(it) + unit) }
        fun flag(icon: ImageVector, name: String) = Said(icon, name, if (t.num(0) == 0.0) "إيقاف" else null)
        fun color(k: Int) = Said(AppIcons.Palette, COLORS_WHOLE[k], null, a?.let(AssColor::parseTag) ?: 0xFFFFFF)
        fun alpha(name: String) = Said(AppIcons.Palette, name, a?.let(AssColor::parseTag)?.let { Words.ltr("${percent(it and 0xFF)}%") })
        fun pair(k: Int) = t.num(k)?.let { x -> t.num(k + 1)?.let { y -> Words.ltr("${number(x)}, ${number(y)}") } }
        return when (t.name) {
            "an" -> Said(AppIcons.Place, "المحاذاة", t.num(0)?.toInt()?.let { ALIGN.getOrNull(it - 1) })
            "a" -> Said(AppIcons.Place, "المحاذاة", t.num(0)?.toInt()?.let { ALIGN.getOrNull(AssStyle.fromSsa(it) - 1) })
            "pos" -> Said(AppIcons.Place, "الموضع", pair(0))
            "move" -> Said(AppIcons.Place, "الحركة", pair(0)?.let { f -> pair(2)?.let { "$f ← $it" } })
            "org" -> Said(AppIcons.Turn, "مركز الدوران", pair(0))
            "fad" -> Said(AppIcons.Fade, "التلاشي", t.num(0)?.let { i -> t.num(1)?.let { o -> "${number(i)} / ${number(o)} م.ث" } })
            "fade" -> Said(AppIcons.Fade, "التلاشي")
            "clip" -> Said(AppIcons.Clip, "الاقتصاص")
            "iclip" -> Said(AppIcons.Clip, "اقتصاص معكوس")
            "t" -> Said(AppIcons.Change, "التحوّل", AssLine.change(t)?.let { c -> if (c.t1 == 0 && c.t2 == 0) null else "${c.t1}–${c.t2} م.ث" })
            "b" -> flag(AppIcons.Bold, "عريض")
            "i" -> flag(AppIcons.Italic, "مائل")
            "u" -> flag(AppIcons.Underline, "تسطير")
            "s" -> flag(AppIcons.Strikeout, "يتوسطه خط")
            "fn" -> Said(AppIcons.Font, "الخط", a?.let(Words::apart))
            "fs" -> Said(AppIcons.Font, "الحجم", a?.let(Words::ltr))
            "fsp" -> Said(AppIcons.Font, "التباعد", n())
            "fscx" -> Said(AppIcons.Font, "التحجيم الأفقي", n("%"))
            "fscy" -> Said(AppIcons.Font, "التحجيم الرأسي", n("%"))
            "fsc" -> Said(AppIcons.Font, "التحجيم")
            "fe" -> if (t.num(0)?.toInt() == AssStyle.AUTO_DIRECTION) Said(AppIcons.Direction, "اتجاه السطر", "تلقائي") else Said(AppIcons.Font, "ترميز الخط", n())
            "c", "1c" -> color(0)
            "2c" -> color(1)
            "3c" -> color(2)
            "4c" -> color(3)
            "alpha" -> alpha("الشفافية")
            "1a" -> alpha("شفافية اللون الأساسي")
            "2a" -> alpha("شفافية اللون الثانوي")
            "3a" -> alpha("شفافية الحد")
            "4a" -> alpha("شفافية الظل")
            "bord" -> Said(AppIcons.Edges, "الحد", n())
            "xbord" -> Said(AppIcons.Edges, "الحد أفقيًا", n())
            "ybord" -> Said(AppIcons.Edges, "الحد رأسيًا", n())
            "shad" -> Said(AppIcons.Edges, "الظل", n())
            "xshad" -> Said(AppIcons.Edges, "الظل أفقيًا", n())
            "yshad" -> Said(AppIcons.Edges, "الظل رأسيًا", n())
            "blur" -> Said(AppIcons.Edges, "التمويه", n())
            "be" -> Said(AppIcons.Edges, "تنعيم الحواف", n())
            "frz", "fr" -> Said(AppIcons.Turn, "الدوران", n("°"))
            "frx" -> Said(AppIcons.Turn, "الدوران حول المحور الأفقي", n("°"))
            "fry" -> Said(AppIcons.Turn, "الدوران حول المحور الرأسي", n("°"))
            "fax" -> Said(AppIcons.Turn, "الميل الأفقي", n())
            "fay" -> Said(AppIcons.Turn, "الميل الرأسي", n())
            "q" -> Said(AppIcons.TwoLines, "التفاف الأسطر", n())
            "r" -> Said(AppIcons.Styles, if (a == null) "إعادة إلى النمط" else "النمط", a?.let(Words::apart))
            "k", "K", "kf", "ko", "kt" -> Said(AppIcons.Mic, "كاريوكي", t.num(0)?.let { String.format(Locale.US, "%.2f", it / 100) + " ث" })
            "p" -> Said(AppIcons.Braces, "رسم")
            "pbo" -> Said(AppIcons.Braces, "إزاحة الرسم", n())
            else -> Said(AppIcons.Braces, Words.ltr(t.toString().take(24)))
        }
    }
}
