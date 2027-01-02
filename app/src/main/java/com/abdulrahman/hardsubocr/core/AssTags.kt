package com.abdulrahman.hardsubocr.core

import java.util.TreeMap

/**
 * 3.0.59: the override tags of a line. They are read as Aegisub 3.5.1 reads them (src/ass_dialogue.cpp, ParseTags;
 * src/ass_override.cpp, the names and the splitting of what is between parentheses; BSD, © Rodrigo Braz Monteiro) and what each
 * of them does to the text after it is libass's ([Look]). A tag that is not touched stays exactly as it was written, whatever it
 * is; so do comments and drawings.
 */
class AssTag(/** Without its backslash: «pos», «1c»; empty: not a tag of the format, or words before the first one. */ val name: String, /** What follows the name, as written. */ val body: String) {
    /** What is between the parentheses, or all that follows the name (tokenize). */
    val args: List<String> by lazy { split(body) }
    fun arg(k: Int): String? = args.getOrNull(k)?.ifEmpty { null }
    fun num(k: Int): Double? = arg(k)?.let(::number)

    override fun toString(): String = if (name.isEmpty()) body else "\\$name$body"
    override fun equals(other: Any?): Boolean = other is AssTag && other.name == name && other.body == body
    override fun hashCode(): Int = name.hashCode() * 31 + body.hashCode()

    companion object {
        /** Every name, the longer ones before those they begin with (load_protos); «kt» and «fsc» are libass's as well. */
        private val NAMES = listOf(
            "alpha", "bord", "xbord", "ybord", "shad", "xshad", "yshad", "fade", "move", "clip", "iclip", "fscx", "fscy", "fsc", "pos", "org", "pbo", "fad", "fsp",
            "frx", "fry", "frz", "fr", "fax", "fay", "1c", "2c", "3c", "4c", "1a", "2a", "3a", "4a", "fe", "ko", "kf", "kt", "be", "blur", "fn", "fs", "an", "c", "b", "i",
            "u", "s", "a", "k", "K", "q", "p", "r", "t"
        )

        /** One tag, with its backslash. */
        fun of(text: String): AssTag {
            if (!text.startsWith('\\')) return AssTag("", text)
            val name = NAMES.firstOrNull { text.startsWith(it, 1) } ?: return AssTag("", text)
            return AssTag(name, text.substring(1 + name.length))
        }

        /** The tags between two braces; [inside] without them. What is between a parenthesis and the first one that shuts belongs to its tag. */
        fun list(inside: String): List<AssTag> {
            val out = ArrayList<AssTag>()
            var held = false
            var start = 0
            for (i in 1 until inside.length) {
                val c = inside[i]
                if (held) { if (c == ')') held = false }
                else if (c == '\\') { out.add(of(inside.substring(start, i))); start = i }
                else if (c == '(') held = true
            }
            if (inside.isNotEmpty()) out.add(of(inside.substring(start)))
            return out
        }

        /** Between the commas; from the first backslash on, what is left is one (the tags of a {\t(…)}). */
        private fun split(body: String): List<String> {
            val t = body.trimStart()
            if (t.isEmpty()) return emptyList()
            if (t[0] != '(') return listOf(t.trim())
            val out = ArrayList<String>()
            var start = 1
            for (i in 1 until t.length) when (t[i]) {
                ')' -> { out.add(t.substring(start, i).trim()); return out }
                ',' -> { out.add(t.substring(start, i).trim()); start = i + 1 }
                '\\' -> { out.add(t.substring(start).trim().let { if (it.endsWith(')')) it.dropLast(1) else it }); return out }
            }
            out.add(t.substring(start).trim())
            return out
        }

        /** As C's atof takes a number: what of the beginning is one. */
        fun number(text: String): Double? = NUMBER.find(text)?.value?.toDoubleOrNull()
        private val NUMBER = Regex("^\\s*[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")
    }
}

/** What a tag may change of the letters after it. [tag]: the one that changes it alone. */
enum class AssProp(val tag: String) {
    FONT("fn"), SIZE("fs"), BOLD("b"), ITALIC("i"), UNDERLINE("u"), STRIKEOUT("s"),
    COLOR1("c"), COLOR2("2c"), COLOR3("3c"), COLOR4("4c"), ALPHA1("1a"), ALPHA2("2a"), ALPHA3("3a"), ALPHA4("4a"),
    BORDER_X("xbord"), BORDER_Y("ybord"), SHADOW_X("xshad"), SHADOW_Y("yshad"), EDGES("be"), BLUR("blur"),
    SCALE_X("fscx"), SCALE_Y("fscy"), SPACING("fsp"), TURN_X("frx"), TURN_Y("fry"), TURN_Z("frz"), SHEAR_X("fax"), SHEAR_Y("fay"), ENCODING("fe");

    companion object {
        val COLORS = listOf(COLOR1, COLOR2, COLOR3, COLOR4)
        val ALPHAS = listOf(ALPHA1, ALPHA2, ALPHA3, ALPHA4)
        val BORDER = listOf(BORDER_X, BORDER_Y)
        val SHADOW = listOf(SHADOW_X, SHADOW_Y)

        /** What the tag [name] changes. */
        fun of(name: String): List<AssProp> = when (name) {
            "bord" -> BORDER
            "shad" -> SHADOW
            "alpha" -> ALPHAS
            "fsc" -> listOf(SCALE_X, SCALE_Y)
            "fr" -> listOf(TURN_Z)
            "1c" -> listOf(COLOR1)
            "r" -> entries
            else -> entries.firstOrNull { it.tag == name }?.let { listOf(it) } ?: emptyList()
        }
    }
}

/** How the letters at a place of a line look: its style, and what the tags before that place made of it (libass, ass_parse.c). */
class Look(private val own: AssStyle, private val styles: (String) -> AssStyle? = { null }) {
    private val v = DoubleArray(AssProp.entries.size)
    var font: String = own.font
        private set
    /** Inside a drawing ({\p1} and on): what follows is not letters. */
    var drawing = 0
        private set

    /** The {\t}s before it that take each of these elsewhere: a tag after them ends them for the letters that follow. */
    private val goes = Array<List<AssTag>>(AssProp.entries.size) { emptyList() }
    private var on = emptyList<AssTag>()
    fun changes(p: AssProp): Boolean = goes[p.ordinal].isNotEmpty()
    /** Whether that very tag is one of them. */
    internal fun changes(p: AssProp, t: AssTag): Boolean = goes[p.ordinal].any { it === t }
    /** Those that change any of [props], as they come, each with what of it does. */
    internal fun way(props: Collection<AssProp>): List<AssTag> {
        if (props.all { goes[it.ordinal].isEmpty() }) return emptyList()
        return on.mapNotNull { t ->
            val here = props.filter { changes(it, t) }
            if (here.isEmpty()) return@mapNotNull null
            val c = AssLine.change(t) ?: return@mapNotNull null
            val tags = c.tags.flatMap { x ->
                val does = AssProp.of(x.name)
                // (a tag that sets others as well says it of these alone)
                if (does.isNotEmpty() && here.containsAll(does)) listOf(x) else if (x.name == "r") emptyList() else does.filter { it in here }.map { AssTag(it.tag, x.body) }
            }
            if (tags.isEmpty()) null else if (tags == c.tags) AssTag(t.name, t.body) else AssLine.written(c.copy(tags = tags))
        }
    }

    operator fun get(p: AssProp): Double = v[p.ordinal]
    val bold: Boolean get() = this[AssProp.BOLD] != 0.0
    val italic: Boolean get() = this[AssProp.ITALIC] != 0.0
    val underline: Boolean get() = this[AssProp.UNDERLINE] != 0.0
    val strikeout: Boolean get() = this[AssProp.STRIKEOUT] != 0.0
    val size: Double get() = this[AssProp.SIZE]
    /** The colour [k] (0 to 3) with its alpha, as a style has it. */
    fun color(k: Int): Int = AssColor.withAlpha(this[AssProp.COLORS[k]].toInt(), this[AssProp.ALPHAS[k]].toInt())

    private fun reset(s: AssStyle) {
        font = s.font
        put(AssProp.SIZE, s.size)
        put(AssProp.BOLD, if (s.bold) 1.0 else 0.0); put(AssProp.ITALIC, if (s.italic) 1.0 else 0.0)
        put(AssProp.UNDERLINE, if (s.underline) 1.0 else 0.0); put(AssProp.STRIKEOUT, if (s.strikeout) 1.0 else 0.0)
        val c = intArrayOf(s.primary, s.secondary, s.outline, s.shadow)
        for (k in 0..3) { put(AssProp.COLORS[k], (c[k] and 0xFFFFFF).toDouble()); put(AssProp.ALPHAS[k], AssColor.alpha(c[k]).toDouble()) }
        for (p in AssProp.BORDER) put(p, s.outlineWidth)
        for (p in AssProp.SHADOW) put(p, s.shadowDepth)
        put(AssProp.EDGES, 0.0); put(AssProp.BLUR, 0.0)
        put(AssProp.SCALE_X, s.scaleX); put(AssProp.SCALE_Y, s.scaleY); put(AssProp.SPACING, s.spacing)
        put(AssProp.TURN_X, 0.0); put(AssProp.TURN_Y, 0.0); put(AssProp.TURN_Z, s.angle); put(AssProp.SHEAR_X, 0.0); put(AssProp.SHEAR_Y, 0.0)
        put(AssProp.ENCODING, s.encoding.toDouble())
    }

    private fun put(p: AssProp, d: Double) { v[p.ordinal] = d; goes[p.ordinal] = emptyList() }

    init { reset(own) }

    fun take(t: AssTag) {
        val n = t.num(0)
        val a = t.arg(0)
        when (t.name) {
            "fn" -> font = if (a == null || a == "0") own.font else a
            "fs" -> put(AssProp.SIZE, when {
                n == null -> own.size
                a!!.startsWith('+') || a.startsWith('-') -> (size * (1 + n / 10)).let { if (it <= 0) own.size else it }
                n <= 0 -> own.size
                else -> n
            })
            "b" -> put(AssProp.BOLD, if (n == null || !(n == 0.0 || n == 1.0 || n >= 100)) (if (own.bold) 1.0 else 0.0) else if (n >= 100) (if (n >= 550) 1.0 else 0.0) else n)
            "i" -> flag(AssProp.ITALIC, n, own.italic)
            "u" -> flag(AssProp.UNDERLINE, n, own.underline)
            "s" -> flag(AssProp.STRIKEOUT, n, own.strikeout)
            "c", "1c" -> color(0, a, own.primary)
            "2c" -> color(1, a, own.secondary)
            "3c" -> color(2, a, own.outline)
            "4c" -> color(3, a, own.shadow)
            "alpha" -> for (k in 0..3) alpha(k, a)
            "1a" -> alpha(0, a)
            "2a" -> alpha(1, a)
            "3a" -> alpha(2, a)
            "4a" -> alpha(3, a)
            "bord" -> for (p in AssProp.BORDER) put(p, n?.coerceAtLeast(0.0) ?: own.outlineWidth)
            "xbord" -> put(AssProp.BORDER_X, n?.coerceAtLeast(0.0) ?: own.outlineWidth)
            "ybord" -> put(AssProp.BORDER_Y, n?.coerceAtLeast(0.0) ?: own.outlineWidth)
            "shad" -> for (p in AssProp.SHADOW) put(p, n?.coerceAtLeast(0.0) ?: own.shadowDepth)
            "xshad" -> put(AssProp.SHADOW_X, n ?: own.shadowDepth)
            "yshad" -> put(AssProp.SHADOW_Y, n ?: own.shadowDepth)
            "be" -> put(AssProp.EDGES, n?.coerceIn(0.0, 127.0) ?: 0.0)
            "blur" -> put(AssProp.BLUR, n?.coerceIn(0.0, 100.0) ?: 0.0)
            "fscx" -> put(AssProp.SCALE_X, n?.coerceAtLeast(0.0) ?: own.scaleX)
            "fscy" -> put(AssProp.SCALE_Y, n?.coerceAtLeast(0.0) ?: own.scaleY)
            "fsc" -> { put(AssProp.SCALE_X, own.scaleX); put(AssProp.SCALE_Y, own.scaleY) }
            "fsp" -> put(AssProp.SPACING, n ?: own.spacing)
            "frx" -> put(AssProp.TURN_X, n ?: 0.0)
            "fry" -> put(AssProp.TURN_Y, n ?: 0.0)
            "frz", "fr" -> put(AssProp.TURN_Z, n ?: own.angle)
            "fax" -> put(AssProp.SHEAR_X, n ?: 0.0)
            "fay" -> put(AssProp.SHEAR_Y, n ?: 0.0)
            "fe" -> put(AssProp.ENCODING, n ?: own.encoding.toDouble())
            "p" -> drawing = n?.toInt()?.coerceAtLeast(0) ?: 0
            "t" -> AssLine.change(t)?.tags?.let { l ->
                val does = l.flatMapTo(LinkedHashSet()) { AssProp.of(it.name) }
                if (does.isNotEmpty()) { on = on.filter { o -> goes.any { g -> g.any { it === o } } } + t; for (p in does) goes[p.ordinal] = goes[p.ordinal] + t }
            }
            "r" -> reset(if (a == null) own else styles(a) ?: own)
        }
    }

    /** The numbers a change sets, [k] (0 to 1) of the way to them. */
    internal fun near(c: AssChange, k: Double) {
        val was = v.copyOf()
        c.tags.forEach(::take)
        for (p in AssProp.entries) if (p !in AssProp.COLORS && v[p.ordinal] != was[p.ordinal]) v[p.ordinal] = was[p.ordinal] + (v[p.ordinal] - was[p.ordinal]) * k
    }

    private fun flag(p: AssProp, n: Double?, or: Boolean) = put(p, if (n == 0.0 || n == 1.0) n else if (or) 1.0 else 0.0)
    private fun color(k: Int, a: String?, or: Int) = put(AssProp.COLORS[k], ((a?.let(AssColor::parseTag) ?: or) and 0xFFFFFF).toDouble())
    private fun alpha(k: Int, a: String?) {
        val s = intArrayOf(own.primary, own.secondary, own.outline, own.shadow)[k]
        put(AssProp.ALPHAS[k], (a?.let(AssColor::parseTag)?.and(0xFF) ?: AssColor.alpha(s)).toDouble())
    }
}

/**
 * A line's text and its tags apart: [plain], the words with nothing in braces among them, and what is in braces, by the place in
 * the words it stands before. As a text it is what it was made of, but for what has been changed.
 */
class TagLine private constructor(
    val plain: String, private val at: TreeMap<Int, List<Group>>,
    /**
     * 3.0.64: its syllables fill from their right, as an Arabic line is read. What players have to be told for it ([FillFromRight]) is in the text it is
     * written as, and nowhere else: whoever asks after its tags and its angles has them as they are seen.
     */
    val fillsFromRight: Boolean = false
) {
    /** What is between two braces: tags, or a comment ([tags] null) as it is. */
    class Group(val tags: List<AssTag>?, val note: String = "") {
        override fun toString(): String = if (tags == null) "{$note}" else tags.joinToString("", "{", "}")
    }

    fun groups(place: Int): List<Group> = at[place] ?: emptyList()
    /** The places that have something in braces before them. */
    val places: List<Int> get() = at.keys.toList()
    val hasTags: Boolean get() = at.values.any { g -> g.any { !it.tags.isNullOrEmpty() } }

    /** Syllables that fill, among its tags. */
    val fills: Boolean get() = count("kf", "K") > 0
    /** The same line, its syllables filled from the right, or from the left as players do. */
    fun filled(fromRight: Boolean): TagLine = if (fromRight == fillsFromRight) this else TagLine(plain, at, fromRight)

    override fun toString(): String = if (fillsFromRight && fills) written(FillFromRight.told(at)) else written(at)
    private fun written(at: Map<Int, List<Group>>): String {
        if (at.isEmpty()) return plain
        val sb = StringBuilder(plain.length + 64)
        var from = 0
        for ((k, g) in at) { sb.append(plain, from, k); g.forEach { sb.append(it) }; from = k }
        return sb.append(plain, from, plain.length).toString()
    }

    /** Tags among the letters, not only before the first of them. */
    val inner: Boolean get() = at.any { (k, g) -> k in 1 until plain.length && g.any { !it.tags.isNullOrEmpty() } }
    /** The line is read from the right: its first letter that has a direction says so. */
    val fromRight: Boolean get() {
        for (c in plain) when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> {}
        }
        return false
    }

    /** Every tag before the letter at [place] and its own, as they come. */
    private inline fun each(until: Int, act: (Int, AssTag) -> Unit) {
        for ((k, g) in at) { if (k > until) break; for (x in g) x.tags?.forEach { act(k, it) } }
    }

    /** How the letter at [place] looks. */
    fun look(place: Int, style: AssStyle, styles: (String) -> AssStyle? = { null }): Look {
        val l = Look(style, styles)
        each(place) { _, t -> l.take(t) }
        return l
    }

    /** The same but for what stands before that letter itself. */
    private fun before(place: Int, style: AssStyle, styles: (String) -> AssStyle?): Look = Look(style, styles).also { l -> each(place - 1) { _, t -> l.take(t) } }

    /** How it looks [ms] from the line's beginning, of the [length] ms it is there: the changes as far as they have come by then. */
    fun lookAt(place: Int, style: AssStyle, ms: Int, length: Int, styles: (String) -> AssStyle? = { null }): Look {
        val l = Look(style, styles)
        each(place) { _, t -> val c = if (t.name == "t") AssLine.change(t) else null; if (c == null) l.take(t) else l.near(c, AssLine.done(c.t1, c.t2, ms, length).let { if (it <= 0.0 || it >= 1.0 || c.accel == 1.0) it else Math.pow(it, c.accel) }) }
        return l
    }

    /** The first tag of these names in the whole line. */
    fun first(vararg names: String): AssTag? {
        for (g in at.values) for (x in g) x.tags?.firstOrNull { it.name in names }?.let { return it }
        return null
    }
    fun last(vararg names: String): AssTag? {
        var f: AssTag? = null
        for (g in at.values) for (x in g) x.tags?.lastOrNull { it.name in names }?.let { f = it }
        return f
    }
    fun count(vararg names: String): Int = at.values.sumOf { g -> g.sumOf { x -> x.tags?.count { it.name in names } ?: 0 } }

    private fun with(change: TreeMap<Int, List<Group>>.() -> Unit): TagLine {
        val t = TreeMap(at)
        t.change()
        // a group left with nothing in it goes; a comment stays
        for (k in t.keys.toList()) t[k]!!.filter { it.tags == null || it.tags.isNotEmpty() }.let { if (it.isEmpty()) t.remove(k) else t[k] = it }
        return TagLine(plain, t, fillsFromRight)
    }

    private fun TreeMap<Int, List<Group>>.map(range: IntRange, f: (AssTag) -> List<AssTag>) {
        for (k in keys.toList()) if (k in range) this[k] = this[k]!!.map { g -> if (g.tags == null) g else g.tags.flatMap(f).let { if (it == g.tags) g else Group(it) } }
    }
    /** [t] at the end of the last group of tags at [place], or in one of its own there. */
    private fun TreeMap<Int, List<Group>>.append(place: Int, t: AssTag) {
        val g = this[place].orEmpty()
        val k = g.indexOfLast { it.tags != null }
        this[place] = if (k < 0) g + Group(listOf(t)) else g.toMutableList().also { it[k] = Group(it[k].tags!! + t) }
    }
    private fun TreeMap<Int, List<Group>>.prepend(place: Int, t: List<AssTag>) {
        val g = this[place].orEmpty()
        val k = g.indexOfFirst { it.tags != null }
        this[place] = if (k < 0) listOf(Group(t)) + g else g.toMutableList().also { it[k] = Group(t + it[k].tags!!) }
    }

    /** Without the tags of these names, wherever they are. */
    fun without(vararg names: String): TagLine = if (count(*names) == 0) this else with { map(0..plain.length) { if (it.name in names) emptyList() else listOf(it) } }

    /** Without the tags of these names, nor any change of what they set. */
    fun free(vararg names: String): TagLine = with {
        map(0..plain.length) { t ->
            if (t.name in names) emptyList()
            else if (t.name != "t") listOf(t)
            else AssLine.change(t)?.let { c -> c.tags.filterNot { it.name in names }.let { left -> if (left.size == c.tags.size) null else if (left.isEmpty()) emptyList() else listOf(AssLine.written(c.copy(tags = left))) } } ?: listOf(t)
        }
    }

    /** {\r…} of styles that have another name now. */
    fun renamed(names: Map<String, String>): String =
        with { map(0..plain.length) { t -> listOf(if (t.name == "r") names[t.arg(0)]?.let { AssTag("r", it) } ?: t else t) } }.toString()

    /** Without any tag; [notes]: without the comments too. */
    fun bare(notes: Boolean = false): TagLine = with { for (k in keys.toList()) this[k] = this[k]!!.filter { it.tags == null && !notes } }

    /** The letters of [range] as their style has them; the tags of the whole line stay. */
    fun bareOver(range: IntRange, style: AssStyle, styles: (String) -> AssStyle? = { null }): TagLine {
        val own = Look(style, styles)
        val props = AssProp.entries.toList()
        // (nor do they go on to anything)
        return with { map(range) { if (it.name == "t") emptyList() else listOf(it) } }.set(range.first, range.last + 1, props, back(own, props), style, styles, this)
    }

    /**
     * A tag of the whole line (its place, its fading, its clip…), once and at its beginning, and without those of [instead]; null:
     * without it.
     */
    fun whole(tag: AssTag?, vararg instead: String): TagLine {
        val gone = without(*(if (tag == null) instead else arrayOf(tag.name, *instead)))
        return if (tag == null) gone else gone.with { append(0, tag) }
    }

    /** Each of [tags] before its letter, after what is said there. */
    fun put(tags: List<Pair<Int, AssTag>>): TagLine = if (tags.isEmpty()) this else with { for ((k, t) in tags) append(k.coerceIn(0, plain.length), t) }

    /** The letters from [from] to [to], with what stands before each of them. */
    fun part(from: Int, to: Int): TagLine {
        val t = TreeMap<Int, List<Group>>()
        for ((k, g) in at) if (k in from until to || k == to && to == plain.length) t[k - from] = g
        return TagLine(plain.substring(from, to), t, fillsFromRight)
    }
    /** [tags] before everything else of it. */
    fun begun(tags: List<AssTag>): TagLine = if (tags.isEmpty()) this else with { prepend(0, tags) }
    /** This line, [between], and [next]. */
    fun with(between: String, next: TagLine): TagLine {
        val t = TreeMap(at)
        val n = plain.length + between.length
        for ((k, g) in next.at) t[k + n] = t[k + n].orEmpty() + g
        return TagLine(plain + between + next.plain, t, fillsFromRight || next.fillsFromRight)
    }
    /** The same words, spaced and broken into lines as [now] has them. */
    fun spaced(now: String): TagLine {
        fun blank(c: Char) = c.isWhitespace() || c == Rtl.RLE || c == Rtl.PDF
        val seen = IntArray(plain.length + 1); for (k in plain.indices) seen[k + 1] = seen[k] + if (blank(plain[k])) 0 else 1
        if (now.count { !blank(it) } != seen[plain.length]) return this
        // where the letter number n is now; what stands before a letter stays before it, what stands after the last one after it
        val letters = now.indices.filter { !blank(now[it]) }
        val t = TreeMap<Int, List<Group>>()
        for ((k, g) in at) {
            val n = seen[k]
            // (at the end of a word it stays there)
            val to = if (k > 0 && !blank(plain[k - 1]) && (k == plain.length || blank(plain[k]))) letters[n - 1] + 1 else letters.getOrElse(n) { now.length }
            t[to] = t[to].orEmpty() + g
        }
        return TagLine(now, t, fillsFromRight)
    }
    /**
     * The words made [now], by whatever knows nothing of tags: a letter that is still there keeps what stands before it; what stood
     * before a word that is another now stands before that one.
     */
    fun reworded(now: String): TagLine {
        if (now == plain) return this
        if (at.isEmpty()) return TagLine(now, at, fillsFromRight)
        // the letters that stayed, by the longest run of them common to both
        var a = 0; while (a < plain.length && a < now.length && plain[a] == now[a]) a++
        var z = 0; while (z < plain.length - a && z < now.length - a && plain[plain.length - 1 - z] == now[now.length - 1 - z]) z++
        val to = IntArray(plain.length) { if (it < a) it else if (it >= plain.length - z) now.length - (plain.length - it) else -1 }
        val n = plain.length - z - a; val m = now.length - z - a
        if (n > 0 && m > 0 && n.toLong() * m < 4_000_000) {
            val long = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) long[i][j] = if (plain[a + i] == now[a + j]) long[i + 1][j + 1] + 1 else maxOf(long[i + 1][j], long[i][j + 1])
            var i = 0; var j = 0
            while (i < n && j < m) if (plain[a + i] == now[a + j]) { to[a + i] = a + j; i++; j++ } else if (long[i + 1][j] >= long[i][j + 1]) i++ else j++
        }
        fun place(k: Int): Int = when {
            k <= 0 -> 0
            k >= plain.length -> now.length
            to[k] >= 0 -> to[k]
            to[k - 1] >= 0 -> to[k - 1] + 1
            else -> (k until plain.length).firstOrNull { to[it] >= 0 }?.let { to[it] } ?: now.length
        }
        val t = TreeMap<Int, List<Group>>()
        for ((k, g) in at) { val p = place(k); t[p] = t[p].orEmpty() + g }
        return TagLine(now, t, fillsFromRight)
    }
    /** What the tags before the letter [place], but for its own, have made of the letters that follow, and what they are on their way to: as few tags as say it. */
    fun said(place: Int, style: AssStyle, styles: (String) -> AssStyle? = { null }): List<AssTag> {
        val l = before(place, style, styles)
        val own = Look(style)
        return stands(l, AssProp.entries.filter { p -> if (p == AssProp.FONT) l.font != own.font else p != AssProp.ENCODING && kotlin.math.abs(l[p] - own[p]) > 1e-6 }) + l.way(AssProp.entries)
    }
    /** Each tag as [f] makes it. */
    fun each(f: (AssTag) -> List<AssTag>): TagLine = with { map(0..plain.length, f) }
    /** Letters are drawn as a figure somewhere in it. */
    val draws: Boolean get() = at.values.any { g -> g.any { x -> x.tags?.any { it.name == "p" && (it.num(0) ?: 0.0) > 0 } == true } }

    /** The tag [t] in place of [was] in the group [group] at [place]; null: without it. */
    fun swap(place: Int, group: Int, k: Int, t: AssTag?): TagLine = with {
        val g = this[place]?.toMutableList() ?: return@with
        val tags = g.getOrNull(group)?.tags?.toMutableList() ?: return@with
        if (k !in tags.indices) return@with
        if (t == null) tags.removeAt(k) else tags[k] = t
        g[group] = Group(tags)
        this[place] = g
    }

    /**
     * [props] of the letters from [from] to [to] made what [tags] say, all of them alike, and nothing else changed: what of them
     * was said among these letters goes, what comes after them looks as it did, and no tag is written that changes nothing. A {\t} that
     * is of these letters alone goes on from there; one that began before them, or goes on after them, is over for them.
     * [was]: the line whose letters after them are to look as they did.
     */
    fun set(from: Int, to: Int, props: List<AssProp>, tags: List<AssTag>, style: AssStyle, styles: (String) -> AssStyle? = { null }, was: TagLine = this): TagLine {
        val a = from.coerceIn(0, plain.length)
        val b = to.coerceIn(a, plain.length)
        if (a == b && plain.isNotEmpty()) return this
        val after = if (b < plain.length) was.look(b, style, styles) else null
        val now = look(a, style, styles)
        val range = a..(if (after == null) plain.length else b - 1)
        val mine = props.toSet()
        // what of a tag touches others as well (\r, \alpha, \bord) stays, and is answered at once
        var line = with {
            map(range) { t ->
                val does = AssProp.of(t.name)
                when { does.isEmpty() || does.none { it in mine } -> listOf(t); mine.containsAll(does) -> emptyList(); else -> listOf(t) + tags }
            }
        }
        val own = line.groups(a).flatMap { it.tags.orEmpty() }.filter { t -> t.name == "t" && props.any { now.changes(it, t) } }
        if (own.isNotEmpty() && own.none { t -> after != null && props.any { after.changes(it, t) } }) line = line.before(a, own[0], props, tags, style, styles)
        else {
            val wanted = Look(style, styles).also { l -> line.each(a) { _, t -> l.take(t) }; tags.forEach(l::take) }
            if (!same(line.look(a, style, styles), wanted, props)) line = line.with { tags.forEach { append(a, it) } }
        }
        for (k in line.at.keys.toList()) if (k in range) line = line.tidy(k, props, style, styles)
        if (after != null) {
            if (!same(line.look(b, style, styles), after, props)) line = line.with { prepend(b, back(was.before(b, style, styles), props)) }
            // (and what was said there to end what is no more)
            if (b in line.at) line = line.tidy(b, props, style, styles)
        }
        return line
    }

    /** [tags] said just before the {\t} [t] at [place], unless what they say is so by then. */
    private fun before(place: Int, t: AssTag, props: List<AssProp>, tags: List<AssTag>, style: AssStyle, styles: (String) -> AssStyle?): TagLine {
        val by = Look(style, styles); val wanted = Look(style, styles)
        var there = false
        each(place) { _, x -> if (x === t) there = true; if (!there) { by.take(x); wanted.take(x) } }
        tags.forEach(wanted::take)
        if (same(by, wanted, props)) return this
        return with { this[place] = this[place]!!.map { g -> g.tags?.indexOfFirst { it === t }?.takeIf { it >= 0 }?.let { k -> Group(g.tags.take(k) + tags + g.tags.drop(k)) } ?: g } }
    }

    /** At [place], tags of [props] that leave them as they are without them go (what a wider tag was answered with, when that said the same). */
    private fun tidy(place: Int, props: List<AssProp>, style: AssStyle, styles: (String) -> AssStyle?): TagLine {
        var line = this
        val g = line.groups(place)
        for (x in g.indices.reversed()) for (k in (g[x].tags?.indices ?: continue).reversed()) {
            val does = AssProp.of(g[x].tags!![k].name)
            if (does.isEmpty() || !props.containsAll(does)) continue
            val less = line.swap(place, x, k, null)
            if (same(less.look(place, style, styles), line.look(place, style, styles), props)) line = less
        }
        return line
    }

    private fun same(a: Look, b: Look, props: List<AssProp>): Boolean = props.all { if (it == AssProp.FONT) a.font == b.font else kotlin.math.abs(a[it] - b[it]) < 1e-6 } && props.all { a.changes(it) == b.changes(it) && (!a.changes(it) || a.way(listOf(it)) == b.way(listOf(it))) }

    /** A {\t} of the line and where it is written: before the letter [place], in the group [group] there, the tag [k] of it. */
    class Change(val place: Int, val group: Int, val k: Int, val what: AssChange)
    /** All of them, in the order they are written. */
    fun changes(): List<Change> = at.flatMap { (p, g) -> g.flatMapIndexed { i, x -> x.tags.orEmpty().mapIndexedNotNull { k, t -> if (t.name != "t") null else AssLine.change(t)?.let { Change(p, i, k, it) } } } }

    /**
     * The change number [n] made [now]; null, or one that changes nothing: taken out. One the line has not yet is written before the
     * letter [from]. What it newly changes it changes up to the letter [to]: those after it look as they did.
     */
    fun change(n: Int, from: Int, to: Int, now: AssChange?, style: AssStyle, styles: (String) -> AssStyle? = { null }): TagLine {
        val a = from.coerceIn(0, plain.length)
        val b = to.coerceIn(a, plain.length)
        val was = changes().getOrNull(n)
        val props = (was?.what?.tags.orEmpty() + now?.tags.orEmpty()).flatMap { AssProp.of(it.name) }.distinct()
        val after = if (b < plain.length) look(b, style, styles) else null
        val tag = now?.takeIf { it.tags.isNotEmpty() }?.let(AssLine::written)
        var line = if (was != null) swap(was.place, was.group, was.k, tag) else if (tag == null) this else with { append(a, tag) }
        if (after != null) {
            val moved = line.look(b, style, styles)
            val had = was?.what?.tags.orEmpty().flatMap { AssProp.of(it.name) }
            props.filter { it !in had && !same(moved, after, listOf(it)) }.let { p -> if (p.isNotEmpty()) line = line.with { prepend(b, back(before(b, style, styles), p)) } }
            if (b in line.at) line = line.tidy(b, props, style, styles)
        }
        return line
    }

    /** The tags that make [props] what they are in [l], and take them where they are on their way to. */
    private fun back(l: Look, props: List<AssProp>): List<AssTag> = stands(l, props) + l.way(props)
    private fun stands(l: Look, props: List<AssProp>): List<AssTag> {
        val left = props.toMutableList()
        val out = ArrayList<AssTag>()
        if (left.containsAll(AssProp.BORDER) && l[AssProp.BORDER_X] == l[AssProp.BORDER_Y]) { out.add(tag("bord", l[AssProp.BORDER_X])); left.removeAll(AssProp.BORDER) }
        if (left.containsAll(AssProp.SHADOW) && l[AssProp.SHADOW_X] == l[AssProp.SHADOW_Y]) { out.add(tag("shad", l[AssProp.SHADOW_X])); left.removeAll(AssProp.SHADOW) }
        for (p in left) out.add(write(p, l))
        return out
    }

    /** What [prop] is over the letters from [from] to [to]: the same for all of them, or null. */
    fun over(from: Int, to: Int, prop: AssProp, style: AssStyle, styles: (String) -> AssStyle? = { null }): Double? {
        val first = look(from, style, styles)[prop]
        for (k in at.keys) if (k in from + 1 until to && look(k, style, styles)[prop] != first) return null
        return first
    }
    fun fontOver(from: Int, to: Int, style: AssStyle, styles: (String) -> AssStyle? = { null }): String? {
        val first = look(from, style, styles).font
        for (k in at.keys) if (k in from + 1 until to && look(k, style, styles).font != first) return null
        return first
    }

    companion object {
        fun parse(raw: String): TagLine {
            if (raw.indexOf('{') < 0) return TagLine(raw, TreeMap())
            val sb = StringBuilder(raw.length)
            val at = TreeMap<Int, List<Group>>()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '{') {
                    // (a brace that is not shut is a letter, as Aegisub and VSFilter have it)
                    val end = raw.indexOf('}', i)
                    if (end >= 0) {
                        val inside = raw.substring(i + 1, end)
                        val g = if (inside.isNotEmpty() && '\\' !in inside) Group(null, inside) else Group(AssTag.list(inside))
                        at[sb.length] = at[sb.length].orEmpty() + if (inside.isEmpty()) Group(null, "") else g
                        i = end + 1
                        continue
                    }
                }
                sb.append(raw[i]); i++
            }
            val l = TagLine(sb.toString(), at)
            // (only what says the very same again is taken for it)
            if (FillFromRight.HALF in raw && l.fills) FillFromRight.seen(at)?.let { q -> val n = TagLine(l.plain, q, true); if (n.toString() == raw) return n }
            return l
        }

        /** How many letters of the words are before the place [at] of the text as it is written. */
        fun letters(raw: String, at: Int): Int {
            var n = 0
            var i = 0
            while (i < at.coerceAtMost(raw.length)) {
                val end = if (raw[i] == '{') raw.indexOf('}', i) else -1
                if (end >= 0) { i = end + 1; continue }
                n++; i++
            }
            return n
        }

        /** The words alone. */
        fun plain(raw: String): String = if (raw.indexOf('{') < 0) raw else parse(raw).plain

        fun tag(name: String, value: Double, places: Int = 3) = AssTag(name, AssStyle.short(value, places))
        fun flag(p: AssProp, on: Boolean) = AssTag(p.tag, if (on) "1" else "0")
        fun color(p: AssProp, c: Int) = AssTag(p.tag, AssColor.tag(c))
        fun alpha(p: AssProp, a: Int) = AssTag(p.tag, AssColor.alphaTag(a))

        fun write(p: AssProp, l: Look): AssTag = when (p) {
            AssProp.FONT -> AssTag(p.tag, l.font)
            in AssProp.COLORS -> color(p, l[p].toInt())
            in AssProp.ALPHAS -> alpha(p, l[p].toInt())
            AssProp.BOLD, AssProp.ITALIC, AssProp.UNDERLINE, AssProp.STRIKEOUT -> flag(p, l[p] != 0.0)
            AssProp.ENCODING, AssProp.EDGES -> AssTag(p.tag, l[p].toInt().toString())
            else -> tag(p.tag, l[p])
        }
    }
}

// ---------------------------------------------------------------------------- the tags of a whole line

/** A place in the script's own measure. */
data class AssPoint(val x: Double, val y: Double)

/** {\move}: from one place to another, between two times (ms from the line's beginning; both 0: all the time it is there). */
data class AssMove(val from: AssPoint, val to: AssPoint, val t1: Int = 0, val t2: Int = 0)

/** {\clip}, {\iclip} ([inverse]): a rectangle, or a [drawing] as it is written. */
data class AssClip(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val inverse: Boolean, val drawing: String? = null)

/** {\t}: [tags] come to be between two times (both 0: all the time the line is there); [accel]: 1 evenly, less faster at first, more faster at last. */
data class AssChange(val t1: Int, val t2: Int, val accel: Double, val tags: List<AssTag>)

object AssLine {
    /**
     * [now] is what a tool, or a pair of braces typed, has made of [was]. Players write what is between two tags each by itself, and
     * lay the pieces out from the left, whichever way they are read: an Arabic line with a word of another colour in it has its words
     * the wrong way round (libass as VSFilter; ass_shaper.c, ass_shaper_reorder). {\\fe-1} has libass read such a line whole, by its own
     * letters: it is put in as the first tags come among the letters of an Arabic line, and goes with the last of them.
     */
    fun inOrder(was: TagLine, now: TagLine, style: AssStyle): TagLine = when {
        style.encoding == AssStyle.AUTO_DIRECTION || !now.fromRight || was.inner == now.inner -> now
        now.inner -> if (now.count("fe") == 0) now.whole(AssTag("fe", "${AssStyle.AUTO_DIRECTION}")) else now
        else -> if (now.first("fe")?.num(0) == AssStyle.AUTO_DIRECTION.toDouble()) now.without("fe") else now
    }
    /** 3.0.64: with its syllables filled from the right, or from the left. (A line turned by its style is turned by itself then: players are told the two together.) */
    fun filled(l: TagLine, fromRight: Boolean, style: AssStyle): TagLine =
        (if (fromRight && style.angle != 0.0 && l.count("frz", "fr") == 0) l.whole(AssTag("frz", AssStyle.short(style.angle, 3))) else l).filled(fromRight)
    /** Read by its own letters, whatever way its style has it. */
    fun auto(l: TagLine, style: AssStyle): Boolean = (l.last("fe")?.let { it.num(0)?.toInt() ?: style.encoding } ?: style.encoding) == AssStyle.AUTO_DIRECTION

    private fun AssTag.point(k: Int): AssPoint? { val x = num(k); val y = num(k + 1); return if (x == null || y == null) null else AssPoint(x, y) }

    /** Of the places a line is given the first counts, whether it stands there or moves from there. */
    private fun placed(l: TagLine): AssTag? {
        for (k in l.places) for (g in l.groups(k)) g.tags?.firstOrNull { (it.name == "pos" && it.args.size == 2) || (it.name == "move" && it.args.size.let { n -> n == 4 || n == 6 }) }?.let { return it }
        return null
    }
    fun pos(l: TagLine): AssPoint? = placed(l)?.takeIf { it.name == "pos" }?.point(0)
    fun move(l: TagLine): AssMove? = placed(l)?.takeIf { it.name == "move" }?.let { t ->
        val a = t.point(0) ?: return null
        val b = t.point(2) ?: return null
        val t1 = t.num(4)?.toInt() ?: 0; val t2 = t.num(5)?.toInt() ?: 0
        AssMove(a, b, minOf(t1, t2), maxOf(t1, t2))
    }
    fun origin(l: TagLine): AssPoint? = l.first("org")?.point(0)

    /** How much of what goes on between [t1] and [t2] (both 0: all the [length] ms the line is there) is done at [ms]. */
    fun done(t1: Int, t2: Int, ms: Int, length: Int): Double {
        val a = if (t1 == 0 && t2 == 0) 0 else t1; val b = if (t1 == 0 && t2 == 0) length else t2
        return if (ms <= a) 0.0 else if (ms >= b) 1.0 else (ms - a).toDouble() / (b - a)
    }
    /** Where a line on its way is by then. */
    fun at(m: AssMove, ms: Int, length: Int): AssPoint = done(m.t1, m.t2, ms, length).let { k -> AssPoint(m.from.x + (m.to.x - m.from.x) * k, m.from.y + (m.to.y - m.from.y) * k) }

    /** Where the text is held by, 1 to 9 as the number pad. */
    fun align(l: TagLine, style: AssStyle): Int = l.first("an", "a")?.let { t ->
        val n = t.num(0)?.toInt() ?: 0
        if (t.name == "an") n.takeIf { it in 1..9 } else if (n in 1..11) AssStyle.fromSsa(if (n and 3 == 0) 5 else n) else null
    } ?: style.alignment

    /** How long it takes to appear and to go, ms; null: no {\fad}, or one of another kind ({\fade} with its seven). */
    fun fade(l: TagLine): Pair<Int, Int>? = l.first("fad", "fade")?.takeIf { it.args.size == 2 }?.let { (it.num(0)?.toInt() ?: 0) to (it.num(1)?.toInt() ?: 0) }
    fun wrap(l: TagLine): Int? = l.last("q")?.num(0)?.toInt()?.takeIf { it in 0..3 }

    fun clip(l: TagLine): AssClip? = l.last("clip", "iclip")?.let { t ->
        if (t.args.size == 4) { val n = (0..3).map { t.num(it)?.toInt() ?: 0 }; AssClip(n[0], n[1], n[2], n[3], t.name == "iclip") }
        else if (t.args.isEmpty()) null else AssClip(0, 0, 0, 0, t.name == "iclip", t.args.joinToString(","))
    }

    fun changes(l: TagLine): List<AssChange> = l.places.flatMap { k -> l.groups(k).flatMap { g -> g.tags.orEmpty().filter { it.name == "t" }.mapNotNull(::change) } }
    fun change(t: AssTag): AssChange? {
        val a = t.args
        val tags = a.lastOrNull()?.takeIf { it.startsWith('\\') }?.let(AssTag::list) ?: return null
        return when (a.size) {
            1 -> AssChange(0, 0, 1.0, tags)
            2 -> AssChange(0, 0, t.num(0) ?: 1.0, tags)
            3 -> AssChange(t.num(0)?.toInt() ?: 0, t.num(1)?.toInt() ?: 0, 1.0, tags)
            else -> AssChange(t.num(0)?.toInt() ?: 0, t.num(1)?.toInt() ?: 0, t.num(2) ?: 1.0, tags)
        }
    }

    private fun n(d: Double, places: Int = 2) = AssStyle.short(d, places)
    private fun p(a: AssPoint) = "${n(a.x)},${n(a.y)}"

    fun place(l: TagLine, at: AssPoint?): TagLine = if (at == null) l.without("pos", "move") else l.whole(AssTag("pos", "(${p(at)})"), "move")
    fun moves(l: TagLine, m: AssMove): TagLine =
        l.whole(AssTag("move", if (m.t1 == 0 && m.t2 == 0) "(${p(m.from)},${p(m.to)})" else "(${p(m.from)},${p(m.to)},${m.t1},${m.t2})"), "pos")
    fun turnsAt(l: TagLine, at: AssPoint?): TagLine = if (at == null) l.without("org") else l.whole(AssTag("org", "(${p(at)})"))
    /** Null, or as the style has it: without a tag for it. */
    fun aligned(l: TagLine, an: Int?, style: AssStyle): TagLine = if (an == null || an == style.alignment) l.without("an", "a") else l.whole(AssTag("an", "$an"), "a")
    fun faded(l: TagLine, inMs: Int, outMs: Int): TagLine = if (inMs <= 0 && outMs <= 0) l.without("fad", "fade") else l.whole(AssTag("fad", "(${inMs.coerceAtLeast(0)},${outMs.coerceAtLeast(0)})"), "fade")
    fun wrapped(l: TagLine, q: Int?): TagLine = if (q == null) l.without("q") else l.whole(AssTag("q", "$q"))
    fun clipped(l: TagLine, c: AssClip?): TagLine = if (c == null) l.without("clip", "iclip") else l.whole(
        AssTag(if (c.inverse) "iclip" else "clip", if (c.drawing != null) "(${c.drawing})" else "(${minOf(c.x1, c.x2)},${minOf(c.y1, c.y2)},${maxOf(c.x1, c.x2)},${maxOf(c.y1, c.y2)})"),
        if (c.inverse) "clip" else "iclip"
    )
    fun written(c: AssChange): AssTag {
        val times = if (c.t1 == 0 && c.t2 == 0) "" else "${c.t1},${c.t2},"
        val accel = if (c.accel == 1.0) "" else n(c.accel, 3) + ","
        return AssTag("t", "($times$accel${c.tags.joinToString("")})")
    }

    /** How high its largest letters are or come to be, in the script's own measure. */
    fun tallest(l: TagLine, style: AssStyle, styles: (String) -> AssStyle? = { null }): Double {
        fun high(x: Look) = x.size * maxOf(x[AssProp.SCALE_X], x[AssProp.SCALE_Y]) / 100
        var most = high(l.look(0, style, styles))
        for (k in l.places) {
            val x = l.look(k, style, styles)
            most = maxOf(most, high(x))
            for (t in x.way(listOf(AssProp.SIZE, AssProp.SCALE_X, AssProp.SCALE_Y))) { change(t)?.tags?.forEach(x::take); most = maxOf(most, high(x)) }
        }
        return most
    }

    /** Where a line lies that is not told where: by its alignment and its margins, its own or its style's (VisualToolBase::GetLinePosition). */
    fun usual(l: TagLine, style: AssStyle, info: CueInfo?, res: Pair<Int, Int>): AssPoint {
        fun margin(own: String?, of: Int) = own?.trim()?.toIntOrNull()?.takeIf { it != 0 } ?: of
        val left = margin(info?.marginL, style.marginL); val right = margin(info?.marginR, style.marginR); val v = margin(info?.marginV, style.marginV)
        val an = align(l, style)
        val (w, h) = res
        val x = when ((an - 1) % 3) { 0 -> left.toDouble(); 1 -> (w + left - right) / 2.0; else -> (w - right).toDouble() }
        val y = when ((an - 1) / 3) { 0 -> (h - v).toDouble(); 1 -> h / 2.0; else -> v.toDouble() }
        return AssPoint(x, y)
    }
    /** Where it is held: where it was told to be, or where it lies by itself. */
    fun anchor(l: TagLine, style: AssStyle, info: CueInfo?, res: Pair<Int, Int>): AssPoint = pos(l) ?: move(l)?.from ?: usual(l, style, info, res)
}

// ---------------------------------------------------------------------------- filled from the right

/**
 * 3.0.64: a syllable that fills ({\\kf}) does so from its left side to its right one, whichever way its words are read; but of a line turned by more
 * than a quarter round ({\\frz} between 90 and 270) from its right to its left, so that one written upwards fills from its beginning
 * (libass, ass_parse.c, ass_process_karaoke_effects, «Fill from right to left»; a player that has no such way fills it from the left, as it would without this). Half a turn about each
 * of the three axes together leaves every letter as it was: {\\frx180\\fry180\\frz180}, and an Arabic line fills as it is sung. With a turn of the
 * line's own, [a], [b] and [c] about them, it is 180 - a, 180 + b and 180 + c.
 */
internal object FillFromRight {
    const val HALF = "\\frx180\\fry180\\frz180"
    private val half = AssTag.list(HALF)

    /** The tags as players are told them. */
    fun told(at: Map<Int, List<TagLine.Group>>): Map<Int, List<TagLine.Group>> {
        val t = TreeMap<Int, List<TagLine.Group>>()
        for ((k, g) in at) t[k] = g.map { x -> if (x.tags == null) x else TagLine.Group(x.tags.flatMap { turned(it, true) }) }
        val g = t[0].orEmpty(); val k = g.indexOfFirst { it.tags != null }
        t[0] = if (k < 0) listOf(TagLine.Group(half)) + g else g.toMutableList().also { it[k] = TagLine.Group(half + it[k].tags!!) }
        return t
    }

    /** Those of a line that was told so, as they are seen; null: it was not. */
    fun seen(at: Map<Int, List<TagLine.Group>>): TreeMap<Int, List<TagLine.Group>>? {
        val g = at[0].orEmpty(); val k = g.indexOfFirst { it.tags != null }
        if (k < 0 || g[k].tags!!.take(3) != half) return null
        val t = TreeMap<Int, List<TagLine.Group>>()
        for ((n, l) in at) {
            val now = l.mapIndexedNotNull { i, x ->
                if (x.tags == null) return@mapIndexedNotNull x
                val own = if (n == 0 && i == k) x.tags.drop(3) else x.tags; val out = ArrayList<AssTag>(); var j = 0
                while (j < own.size) { out += turned(own[j], false); j += if (own[j].name == "r" && own.subList(j + 1, own.size).take(3) == half) 4 else 1 }
                if (own.isEmpty()) null else TagLine.Group(out)
            }
            if (now.isNotEmpty()) t[n] = now
        }
        return t
    }

    private fun turned(t: AssTag, to: Boolean): List<AssTag> = when (t.name) {
        "frz", "fr", "fry" -> listOf(AssTag(t.name, by(t.body) { if (to) it + H else it - H }))
        "frx" -> listOf(AssTag(t.name, by(t.body) { H - it }))
        // (its own look anew: turned anew as well)
        "r" -> if (to) listOf(t) + half else listOf(t)
        "t" -> t.body.indexOf('\\').let { i -> if (i < 0) listOf(t) else {
            val end = if (t.body.endsWith(')')) t.body.length - 1 else t.body.length
            listOf(AssTag("t", t.body.substring(0, i) + AssTag.list(t.body.substring(i, end)).flatMap { turned(it, to) }.joinToString("") + t.body.substring(end)))
        } }
        else -> listOf(t)
    }
    private val H = java.math.BigDecimal(180)
    private fun by(body: String, f: (java.math.BigDecimal) -> java.math.BigDecimal): String =
        f(body.trim().toBigDecimalOrNull() ?: java.math.BigDecimal(AssTag.number(body) ?: 0.0)).let { if (it.signum() == 0) "0" else it.stripTrailingZeros().toPlainString() }
}
