package com.abdulrahman.hardsubocr.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * HYDRA (3.0.63): the typesetting tool of Aegisub's users, by unanimated: tags put into many lines at once and at any place in
 * them, transforms, gradients, and what clips, drawings and shadows are made of. Brought over from its own code, version 6.1 — the
 * last one, ua.HYDRA.lua of github.com/unanimated/luaegisub, in the public domain (the Unlicense) — function by function, with its
 * own patterns ([LuaPattern]); app/src/test/resources/hydra has what the original itself makes of a great many lines, and the
 * tests hold this against it.
 *
 * Where the original does not do what its own manual says, this does: a relative transform is measured from each line by itself,
 * not from the lines before it too; the first part of a line split in three ends where it should; a gradient by line reaches the
 * lines that begin with no tags; «add with each line» and the italics of tags put before every letter are not lost. A comment at a
 * line's beginning stays, a gradient over one line is none, and tashkeel is never parted from its letter.
 */
class Hydra(private val styles: (SubEntry) -> AssStyle, /** The script's picture. */ private val wide: Int, private val high: Int) {

    /** The tags chosen, with their values. */
    data class Tags(
        /** By the tag's name, of [VALUES]. */
        val values: Map<String, Double> = emptyMap(),
        /** The four colours, 1 to 4: 0xBBGGRR. */
        val colors: Map<Int, Int> = emptyMap(),
        /** Their transparency, 1 to 4, and that of all of them at once, 0. */
        val alphas: Map<Int, Int> = emptyMap(),
        /** Turned about in each line: «b», «i», «u», «s». */
        val flags: Set<Char> = emptySet(),
        val align: Int? = null,
        /** How long the line comes and goes, ms; [fadeAll]: the first line comes, and the last one goes. */
        val fade: Pair<Double, Double>? = null, val fadeAll: Boolean = false,
        val oneRow: Boolean = false,
        /** Any other tags, as they are written. */
        val more: String = ""
    ) {
        /** Those that can change in time and from letter to letter, as HYDRA writes them («gettags»). */
        fun written(): String = buildString {
            for (t in VALUES) values[t]?.let { append('\\').append(t).append(number(it)) }
            for (k in 1..4) colors[k]?.let { append(if (k == 1) "\\c" else "\\${k}c").append(AssColor.tag(it)) }
            for (k in 0..4) alphas[k]?.let { append(if (k == 0) "\\alpha" else "\\${k}a").append(AssColor.alphaTag(it)) }
            if (more != "\\") append(more)
        }
        val any: Boolean get() = values.isNotEmpty() || colors.isNotEmpty() || alphas.isNotEmpty() || flags.isNotEmpty() || align != null || fade != null || oneRow || more.length > 1

        /** These, with what the app's own tools have set: [tags]; those HYDRA has no place for go as they are written. */
        fun and(tags: List<AssTag>): Tags {
            val v = LinkedHashMap(values); val c = LinkedHashMap(colors); val a = LinkedHashMap(alphas); val rest = StringBuilder()
            for (t in tags) when (t.name) {
                in VALUES -> t.num(0)?.let { v[t.name] = it }
                "c", "1c", "2c", "3c", "4c" -> t.arg(0)?.let(AssColor::parseTag)?.let { c[if (t.name == "c") 1 else t.name[0] - '0'] = it and 0xFFFFFF }
                "1a", "2a", "3a", "4a", "alpha" -> t.arg(0)?.let(AssColor::parseTag)?.let { a[if (t.name == "alpha") 0 else t.name[0] - '0'] = it and 0xFF }
                else -> rest.append(t)
            }
            return copy(values = v, colors = c, alphas = a, more = more.trimEnd('\\') + rest)
        }
    }

    /** Where in a line the tags go. */
    enum class Place { START, BEFORE_LAST, SHARE, PATTERN, SECTION, EVERY_LETTER, EVERY_WORD, POSITION, BELL, WAVE, BREAK, MARK }
    enum class Mode { NORMAL, FIRST, ALL, BLOCKS }
    enum class Gradient { VERTICAL, HORIZONTAL, LETTERS, LINES }
    enum class Special {
        CLEAN, SORT, X_TO_Y, Y_TO_X, TURN_CLIP, CLIP_TO_DRAWING, DRAWING_TO_CLIP, SIZE_FROM_CLIP, SHADOW_FROM_CLIP, SPLIT_SHADOW, DEPTH,
        STRIKEOUT, COLOR_FIRST, BACK_AND_FORTH, CHECKERS, OVERLAPS, THREE
    }

    /** Which of the lines: null, any; [except]: all but those. */
    data class Only(val layer: Int? = null, val style: String? = null, val actor: String? = null, val effect: String? = null, val text: String = "", val except: Boolean = false) {
        fun takes(e: SubEntry, styleOf: String): Boolean {
            fun <T> ok(want: T?, has: T) = want == null || (want == has) != except
            return ok(layer, e.info?.layer ?: 0) && ok(style, styleOf) && ok(actor, e.info?.actor ?: "") && ok(effect, e.info?.effect ?: "") && (text.isEmpty() || text in e.text)
        }
    }

    data class Ask(
        val tags: Tags = Tags(), val only: Only = Only(),
        /** [at]: what [place] is told by: a text with an asterisk in it, a word, how many letters. [share]: how far into the line. */
        val place: Place = Place.START, val at: String = "", val share: Double = 0.5,
        /** Each line's values are so much more than those of the one before. */
        val add: Double = 0.0,
        /** The change: from [t1] until [t2] ms ([fromEnd]: before the line's end), how it goes, and how much later each line, or each block of tags, begins. */
        val t1: Double = 0.0, val t2: Double = 0.0, val fromEnd: Boolean = false, val accel: Double = 1.0, val mode: Mode = Mode.NORMAL, val shift: Double = 0.0, val relative: Boolean = false,
        /** The gradient: how high a stripe is; the chosen look in the middle; colours by their hue; the shorter way round; the end from the last line's own tags; how many letters go together; after how many of them its middle is. */
        val gradient: Gradient = Gradient.LETTERS, val stripe: Double = 2.0, val centred: Boolean = false, val hue: Boolean = false, val shorter: Boolean = false, val last: Boolean = false, val letters: Int = 1, val middle: Int? = null,
        /** 3.0.64: a gradient across begins at the right; null: at the side the line's words begin at. */
        val fromRight: Boolean? = null
    )

    /** Why a line stays as it was. */
    enum class Why { DRAWING, NO_TEXT, NOT_FOUND, OTHER_TEXT, SHORT, NO_MARK, NO_BREAK, ALREADY, ONE_LINE, NO_SHADOW, NO_CLIP, NO_STRIKEOUT, TOO_LONG, NOT_MEANT }
    /** What cannot be done at all: nothing is changed. [line]: by its place among those given. */
    class Stop(val why: Why, val line: Int = -1) : Exception(why.name)

    /** A line that came out: [of], by its place among those given, is the one it was made of. */
    class Out(val of: Int, val e: SubEntry)
    /** [lines]: all of them, in order; [changed]: how many of those given are no more as they were; [whys]: why the others are. [picked]: of [Special.OVERLAPS], the lines chosen. */
    class Done(val lines: List<Out>, val changed: Int, val whys: Set<Why>, val picked: List<Int>? = null)

    // ================================================================================ tags and transforms (HYDRA's head 9)

    fun apply(all: List<SubEntry>, ask: Ask): Done = tags(all, ask, false)
    fun transform(all: List<SubEntry>, ask: Ask): Done = tags(all, ask, true)

    private fun tags(all: List<SubEntry>, ask: Ask, trans: Boolean): Done {
        if (!ask.tags.any) throw Stop(Why.NO_MARK)
        val ortags = ask.tags.written(); val place = ask.at
        if (ask.place == Place.MARK && place.replace("*", "").isEmpty()) throw Stop(Why.NO_TEXT)
        val whys = LinkedHashSet<Why>(); var z0 = -1; var changed = 0
        val out = all.mapIndexed { z, e ->
            if (!meant(e, ask)) { whys += Why.NOT_MEANT; return@mapIndexed Out(z, e) }
            z0++
            var text = e.text; val visible = nobrea(text); val style = styles(e)
            if (text.lmatch("^{\\") == null) text = "{\\HYDRA}$text"
            // (an asterisk of the line itself is none of ours)
            val inside = ask.place != Place.START && !(ask.place == Place.MARK && '*' in visible)
            val tags = if (ask.add != 0.0) byLine(ortags, ask.add * z0) else ortags
            text = if (trans) transformed(text, tags, e, z0, ask, inside) else regular(text, tags, visible, style, z, all.size, z0, ask, inside, whys)
            text = text.lsub("\\HYDRA", "").lsub("\\t%([^\\%)]-%)", "").lsub("{}", "")
            if (text == e.text) { if (whys.isEmpty()) whys += Why.ALREADY } else changed++
            Out(z, e.copy(text = text))
        }
        return Done(out, changed, whys)
    }

    private fun transformed(text0: String, tags: String, e: SubEntry, z0: Int, ask: Ask, inside: Boolean): String {
        var text = text0; val long = (e.endMs - e.startMs).toDouble()
        val tin = if (ask.fromEnd) long - ask.t1 else ask.t1; val tout = if (ask.fromEnd) long - ask.t2 else ask.t2
        fun t(by: Double) = "\\t(" + number(tin + by) + "," + number(tout + by) + "," + number(ask.accel) + ",\\alltagsgohere)}"
        when (ask.mode) {
            Mode.NORMAL -> {
                val tnorm = t(if (ask.shift != 0.0) ask.shift * z0 else 0.0)
                if (inside && ask.place == Place.MARK) {
                    val initags = text.lmatch("^{\\[^}]-}") ?: ""; val replace = ask.at.replace("*", "{$tnorm")
                    if (nobra(text) == nobra(replace)) text = initags + textmod(text, replace)
                } else text = text.lsub("^({\\[^}]*)}") { it[0] + tnorm }
            }
            Mode.FIRST -> text = text.lsub("^(.-\\t%b())") { it[0].lsub("%)$", "\\alltagsgohere)") }
            Mode.ALL -> text = text.lsub("(\\t%b())") { it[0].lsub("%)$", "\\alltagsgohere)") }
            Mode.BLOCKS -> { var n = 0; text = text.lsub("({\\[^}]*)}") { it[0] + t(if (ask.shift != 0.0) ask.shift * n++ else 0.0) } }
        }
        /** The tags of [transform], their values added to those a block, [has], has of its own already. */
        fun more(transform: String, has: String): String = transform.lsub("(\\%a+)([%d%.%-]+)") { (tag, v) ->
            has.lmatch(tag + "([%d%.%-]+)")?.toDoubleOrNull()?.let { old -> tag + number(old + (v.toDoubleOrNull() ?: 0.0)) }
        }
        if (!ask.relative) text = text.replace("\\alltagsgohere", tags)
        else if (ask.mode != Mode.BLOCKS) text = text.replace("\\alltagsgohere", more(tags, text.lmatch(STAG) ?: ""))
        else text = text.lsub(ATAG) { (b) -> if ("\\alltagsgohere" in b) b.replace("\\alltagsgohere", more(tags, b)) else null }
        return text.lsub("\\t%(0,0,1,", "\\t(").lsub("\\t(%b())") { "\\t" + duplikill(it[0]) }.lsub(ATAG) { cleantr(it[0]) }
    }

    private fun regular(text0: String, tags0: String, visible: String, style: AssStyle, z: Int, of: Int, /** Among the lines meant. */ z0: Int, ask: Ask, inside: Boolean, whys: MutableSet<Why>): String {
        // transforms are out of the way for now
        var text = text0.lsub(ATAG) { duplikill(it[0]) }.lsub("\\t(%b())") { "\\tra" + it[0].replace('\\', '/') }
        val flags = ask.tags.flags
        val tags = if (!inside) tags0 else tags0 + (if ('s' in flags) "\\s1" else "") + (if ('u' in flags) "\\u1" else "") + (if ('b' in flags) "\\b1" else "") + (if ('i' in flags) "\\i1" else "")
        if (tags.isNotEmpty()) {
            val drawing = text.lmatch("\\p1") != null
            if (inside && drawing) whys += Why.DRAWING
            if (inside && visible.isEmpty()) whys += Why.NO_TEXT
            if (inside && !drawing && visible.isNotEmpty()) text = placed(text, tags, z0, ask, whys)
            else if (!inside) {
                for (t in tags.lall("\\%d?%a[^\\]*")) text = addtag3(t.first, text)
                text = text.lsub(STAG) { (b) -> var a = b; while (true) { val (n, r) = a.lsubn("(\\[1234]a%b&&)(.-)(\\alpha%b&&)", "%2%3%1"); a = n; if (r == 0) break }; a }
            }
            text = text.lsub(ATAG) { duplikill(it[0]) }
            text = breaksOut(text).lsub("{}", "")
        }
        if (!inside) {
            // what does not change in time
            if ('s' in flags) text = bolts(text, "\\s", style.strikeout)
            if ('u' in flags) text = bolts(text, "\\u", style.underline)
            if ('b' in flags) text = bolts(text, "\\b", style.bold)
            if ('i' in flags) text = bolts(text, "\\i", style.italic)
            ask.tags.fade?.let { (a, b) ->
                val comes = if (ask.tags.fadeAll && z > 0) 0.0 else a; val goes = if (ask.tags.fadeAll && z < of - 1) 0.0 else b
                text = text.lsub("\\fad%([%d%.%,]-%)", "")
                if (!ask.tags.fadeAll || comes != 0.0 || goes != 0.0) text = text.lsub("^{\\") { "{\\fad(${number(comes)},${number(goes)})\\" }
            }
            if (ask.tags.oneRow) text = if (text.lmatch("\\q2") != null) text.lsub("\\q2", "") else text.lsub("^{\\", "{\\q2\\")
            ask.tags.align?.let { n -> text = if (text.lmatch("\\an%d") != null) text.lsub("\\an(%d)", "\\an$n") else text.lsub("^{\\", "{\\an$n\\") }
        }
        return text.lsub("\\tra(%b())") { "\\t" + it[0].replace('/', '\\') }
    }

    /** The tags at a place within the line. */
    private fun placed(text0: String, tags: String, z: Int, ask: Ask, whys: MutableSet<Why>): String {
        val initags = text0.lmatch(STAG) ?: ""
        var text = text0.lsub("(\\[Nh])", "{%1}")
        val orig = text; val v1 = nobra(orig); val block = wrap(tags); val place = ask.at
        when (ask.place) {
            Place.BEFORE_LAST -> {
                var after = ""
                while (true) { val c = text.lmatch("(%b{})$") ?: break; after = c + after; text = text.lsub("%b{}$", "") }
                val k = lettersOf(text).lastOrNull() ?: ""
                text = text.dropLast(k.length) + block + k + after
            }
            Place.SHARE -> {
                val n = floor(lettersOf(nobrea1(text)).size * ask.share).toInt()
                text = "{·}$text".lsub("{·}({\\[^}]-})", "%1{·}")
                repeat(n) {
                    text = text.lsub("{·}(%b{})", "%1{·}")
                    val at = text.indexOf("{·}") + 3
                    if (at < text.length && text[at] != '{') { val c = lettersOf(text.substring(at).substringBefore('{')).first(); text = text.substring(0, at - 3) + c + "{·}" + text.substring(at + c.length) }
                }
                text = text.lsub("{(·)}") { block }.lsub("({" + esc(tags) + "})(%b{})", "%2%1")
            }
            Place.PATTERN -> {
                val (a, b) = place.lgroups("(.*)%*(.*)") ?: throw Stop(Why.NO_MARK)
                if (a.isEmpty() && b.isEmpty()) throw Stop(Why.NO_TEXT)
                text = nobrea(text).replace(a + b, a + block + b)
                text = initags + textmod(orig, text)
                if (text == orig) whys += Why.NOT_FOUND
            }
            Place.SECTION -> {
                if (place.isEmpty()) throw Stop(Why.NO_TEXT)
                var tgs2 = ""
                for (f in tags.lall("\\%d?%a+")) {
                    val tg = f.first; val txt1 = text.lmatch("^%b{}.-" + esc(place)) ?: text.lmatch("^.-" + esc(place)) ?: ""
                    var tg2 = (if (tg == "\\fs") txt1.lmatch("^.*(\\fs%d+).-$") else txt1.lmatch("^.*($tg[^\\}]+).-$")) ?: tg
                    tg2 = tg2.lsub("(\\[ibus])%d") { it[0] + "0" }
                    tgs2 += tg2
                }
                text = nobrea(text).lsub("^(.-)(" + esc(place) + "%s*)(.*)$") { (a, b, c) -> "$a{$tags}$b{$tgs2}$c" }
                text = initags + textmod(orig, text)
                if (text == orig) whys += Why.NOT_FOUND
            }
            Place.EVERY_LETTER -> text = initags + textmod(orig, lettersOf(nobra(text)).joinToString("") { block + it })
            Place.EVERY_WORD -> text = initags + textmod(orig, nobra(text).lsub("%S+") { block + it[0] })
            Place.POSITION -> {
                val k = lettersOf(nobra(text)); var n = place.lmatch("^%-?%d+")?.toIntOrNull() ?: 0; val more = place.lmatch(".([%+%-]%d+)")?.toIntOrNull() ?: 0
                if (n < 0) n += k.size
                n = maxOf(0, n + more * z)
                if (n < k.size) text = initags + textmod(orig, k.take(n).joinToString("") + block + k.drop(n).joinToString("")) else whys += Why.SHORT
            }
            Place.BELL, Place.WAVE -> {
                val mark = if (ask.place == Place.BELL) BELL else WAVE
                while (true) { val (t, r) = text.lsubn("$mark({[^}]*})", "%1$mark"); text = t; if (r == 0) break }
                if (mark !in text) whys += Why.NO_MARK else text = text.replace(mark, block)
            }
            Place.BREAK -> if ("\\N" !in text) whys += Why.NO_BREAK else text = text.replace("\\N", tags)
            Place.MARK, Place.START -> {
                val replace = place.replace("*", block).replace("\\N", "")
                if (v1 == nobra(replace)) text = initags + textmod(orig, replace) else whys += Why.OTHER_TEXT
            }
        }
        return tagmerge(text.lsub("{(\\[Nh])}", "%1"))
    }

    // ================================================================================ gradients

    fun gradient(all: List<SubEntry>, ask: Ask): Done {
        var tags = ask.tags.written(); if (tags.isEmpty()) throw Stop(Why.NO_MARK)
        val meant = all.map { meant(it, ask) }; val whys = LinkedHashSet<Why>(); if (false in meant) whys += Why.NOT_MEANT
        val byLines = ask.gradient == Gradient.LINES; val count = meant.count { it }
        if (byLines && ask.last) all.lastOrNull()?.let { l ->
            val st = l.text.lmatch(STAG) ?: ""
            for (f in tags.lall("\\[^\\]+").toList()) { val tag = f.first.lmatch("\\%d?%a+") ?: continue; st.lmatch(tag + "([^\\})]+)")?.let { tags = tags.replace(f.first, tag + it) } }
        }
        // the first line's own look is where a gradient from line to line begins
        val tags1 = detra(all.firstOrNull()?.text?.lsub("\\1c", "\\c")?.lmatch(STAG) ?: ""); var z1 = 0; var changed = 0
        val out = ArrayList<Out>()
        for ((z, e) in all.withIndex()) {
            if (!meant[z]) { out += Out(z, e); continue }
            val made: List<String> = when (ask.gradient) {
                Gradient.VERTICAL, Gradient.HORIZONTAL -> stripes(e, tags, ask, z)
                Gradient.LETTERS -> listOf(letters(e, tags, ask, whys))
                Gradient.LINES -> { z1++; if (count < 2) { whys += Why.ONE_LINE; listOf(e.text) } else listOf(byLine(e, tags, tags1, z1, count, ask)) }
            }
            if (made.size > 1 || made[0] != e.text) changed++ else if (whys.isEmpty()) whys += Why.ALREADY
            for (t in made) out += Out(z, e.copy(text = t))
        }
        return Done(out, changed, whys)
    }

    /** What the tag [tg] is at step [l] of [total], from [v1] to [v2]; null: it is none that has steps between. */
    private fun step(tg: String, v1: String, v2: String, total: Int, l: Int, ask: Ask): String? {
        val turns = ask.shorter && tg.lmatch("fr") != null
        val b = if (turns) half(value(v2)) else value(v2)
        // (3.0.63: the shorter way indeed: from 253° to 87° is not by way of 0)
        val a = if (!turns) value(v1) else half(value(v1)).let { if (it - b > 180) it - 360 else if (b - it > 180) it + 360 else it }
        val k = if (total <= 1) 0.0 else (l - 1.0).pow(ask.accel) / (total - 1.0).pow(ask.accel)
        return when {
            tg.lmatch("^\\%d?c$") != null -> if (ask.hue) byHue(v1, v2, total, l, ask.shorter) else color(v1, v2, k)
            tg.lmatch("^\\%d?a$") != null || tg == "\\alpha" -> hexes(v1, v2, k)
            tg.lmatch("^\\[fbsxy]") != null && tg != "\\fn" && tg != "\\b" && tg != "\\s" -> number(round(k * (b - a) + a, 2))
            else -> null
        }
    }

    /** Which step the [l]-th of [total] has, and of how many: there, or there and back. */
    private fun steps(l: Int, total: Int, ask: Ask): Pair<Int, Int> { if (!ask.centred) return l to total; val half = (total + 1) / 2; return (if (l > half) total - l + 1 else l) to half }

    private fun stripes(e: SubEntry, tags: String, ask: Ask, z: Int): List<String> {
        val text = held(e.text); val style = styles(e); var initags = text.lmatch(STAG) ?: ""
        val c = initags.lgroups("clip%(([%d%.%-]+),([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)")?.map { it.toDoubleOrNull() ?: 0.0 } ?: throw Stop(Why.NO_CLIP, z)
        val x1 = floor(c[0]); val y1 = floor(c[1]); val x2 = ceil(c[2]); val y2 = ceil(c[3]); val down = ask.gradient == Gradient.VERTICAL
        val total = ceil((if (down) y2 - y1 else x2 - x1) / ask.stripe).toInt(); val back = ask.fromRight ?: TagLine.parse(e.text).fromRight
        if (total < 2) throw Stop(Why.SHORT, z)
        if (total > MOST) throw Stop(Why.TOO_LONG, z)
        if (initags.lmatch("\\pos") == null && initags.lmatch("\\move") == null) initags = getpos(e, style, initags)
        return List(total) { k ->
            val (ln, count) = steps(k + 1, total, ask); var stags = initags; var text2 = text
            for (f in tags.lall("(\\%d?%a+)([^\\]+)")) {
                val (tg, v2) = f.groups; val v1 = initags.lmatch("^{[^}]-$tg([%d%-&][^\\}]*)") ?: styled(tg, style)
                var vc = step(tg, v1, v2, count, ln, ask) ?: v2
                stags = addtag3(tg + vc, stags)
                stags = stags.lsub("clip%(([%d%.%-]+),([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)") {
                    if (down) { val b = y1 + k * ask.stripe; "clip(${number(x1)},${number(b)},${number(x2)},${number(b + ask.stripe)}" }
                    else { val a = if (back) x2 - (k + 1) * ask.stripe else x1 + k * ask.stripe; "clip(${number(a)},${number(y1)},${number(a + ask.stripe)},${number(y2)}" }
                }
                text2 = text2.lsub("(.)($ATAG)") { (a, block) -> block.lmatch("^{[^}]-$tg([%d%-&][^\\}]*)")?.let { own -> step(tg, own, v2, count, ln, ask)?.let { vc = it } }; a + addtag3(tg + vc, block) }
            }
            freed(text2.lsub(STAG) { stags })
        }
    }

    private fun letters(e: SubEntry, tags: String, ask: Ask, whys: MutableSet<Why>): String {
        val text = held(e.text); val style = styles(e); val visible = nobrea(text); val all = lettersOf(visible); val n = ask.letters.coerceAtLeast(1)
        if (text.lmatch("\\p1") != null) { whys += Why.DRAWING; return e.text }
        if (all.size < 2 || n >= all.size && all.size > 1 && all.chunked(n).size < 2) { whys += if (all.isEmpty()) Why.NO_TEXT else Why.SHORT; return e.text }
        val ltr = all.chunked(n).map { it.joinToString("") }
        var initags = text.lmatch(STAG) ?: ""; val tag = Array(ltr.size) { StringBuilder() }
        for (f in tags.lall("(\\%d?%a+)([^\\]+)")) {
            val (tg, v2) = f.groups; val v1 = text.lmatch("^{[^}]-$tg([%d%-&][^\\}]*)") ?: styled(tg, style)
            initags = addtag3(tg + (step(tg, v1, v2, 2, 1, ask)?.takeIf { ask.shorter && value(it) != value(v1) && tg.lmatch("fr") != null } ?: v1), initags)
            for (l in 2..ltr.size) {
                // (a middle of one's own: so many letters lead to it, and the rest from it)
                val m = ask.middle?.takeIf { ask.centred && it in 1 until ltr.size }
                val (ln, count) = if (m != null) (if (l <= m) l to m else ltr.size - l + 1 to ltr.size - m) else steps(l, ltr.size, ask)
                tag[l - 1].append(tg).append(step(tg, v1, v2, count, ln, ask) ?: continue)
            }
        }
        val nt = ltr.withIndex().joinToString("") { (k, c) -> if (k == 0) c else "{${tag[k]}}$c" }
        val orig = e.text.lsub("\\1c", "\\c").lsub("(\\[Nh])", "{%1}")
        val got = breaksOut((initags + textmod(orig, nt)).lsub(ATAG) { duplikill(it[0]) }).lsub("{}", "")
        return freed(got).takeIf { nobrea(it) == visible } ?: e.text
    }

    private fun byLine(e: SubEntry, tags: String, tags1: String, z1: Int, total: Int, ask: Ask): String {
        val text = held(e.text); val style = styles(e); val (ln, count) = steps(z1, total, ask); val initags = text.lmatch(STAG); var stags = initags ?: ""
        for (f in tags.lall("(\\%d?%a+)([^\\]+)")) {
            val (tg, v2) = f.groups; val v1 = tags1.lmatch("^{[^}]-$tg([%d%-&][^\\}]*)") ?: styled(tg, style)
            stags = addtag3(tg + (step(tg, v1, v2, count, ln, ask) ?: v2), stags)
        }
        return freed(if (initags == null) stags + text else text.lsub(STAG) { stags })
    }

    // ================================================================================ special functions

    fun special(what: Special, all: List<SubEntry>, ask: Ask): Done {
        if (what == Special.OVERLAPS) return Done(all.mapIndexed { z, e -> Out(z, e) }, 0, emptySet(), overlaps(all))
        val transphorm = ask.tags.written()
        if ((what == Special.STRIKEOUT || what == Special.BACK_AND_FORTH) && transphorm.isEmpty()) throw Stop(Why.NO_MARK)
        if (what == Special.BACK_AND_FORTH && ask.shift <= 0 || what == Special.THREE && ask.t1 <= 0 && ask.t2 <= 0) throw Stop(Why.SHORT)
        val whys = LinkedHashSet<Why>(); var changed = 0; val out = ArrayList<Out>()
        for ((z, e) in all.withIndex()) {
            if (!meant(e, ask)) { whys += Why.NOT_MEANT; out += Out(z, e); continue }
            val made: List<SubEntry> = when (what) {
                Special.DEPTH -> depth(e)?.also { changed++ } ?: listOf(e).also { whys += Why.NO_SHADOW }
                Special.THREE -> three(e, ask)?.also { changed++ } ?: listOf(e).also { whys += Why.TOO_LONG }
                else -> {
                    val was = e.text.lsub("\\1c", "\\c"); val text = one(what, was, e, z, transphorm, ask)
                    if (text != was) { changed++; listOf(e.copy(text = text)) } else {
                        whys += when (what) { Special.TURN_CLIP, Special.CLIP_TO_DRAWING -> Why.NO_CLIP; Special.SPLIT_SHADOW -> Why.NO_SHADOW; Special.STRIKEOUT -> Why.NO_STRIKEOUT; Special.DRAWING_TO_CLIP -> Why.DRAWING; else -> Why.ALREADY }
                        listOf(e)
                    }
                }
            }
            for (l in made) out += Out(z, l)
        }
        return Done(out, changed, whys)
    }

    private fun one(what: Special, text0: String, e: SubEntry, z: Int, transphorm: String, ask: Ask): String {
        var text = text0; val style = styles(e)
        when (what) {
            Special.X_TO_Y -> if (text.lmatch("\\fscx[%d%.]") != null) text = text.lsub("\\fscy[%d%.]+", "").lsub("\\fscx([%d%.]+)", "\\fscx%1\\fscy%1")
            Special.Y_TO_X -> if (text.lmatch("\\fscy[%d%.]") != null) text = text.lsub("\\fscx[%d%.]+", "").lsub("\\fscy([%d%.]+)", "\\fscx%1\\fscy%1")
            Special.SPLIT_SHADOW -> text = text.lsub("\\shad([%d%.]+)", "\\xshad%1\\yshad%1").lsub(ATAG) { duplikill(it[0]) }
            Special.COLOR_FIRST -> {
                val tags = text.lmatch(STAG) ?: ""; text = text.lsub(STAG, "")
                val klrs = text.lall("\\[1234]?c&H%x+&").joinToString("") { it.first }
                text = text.lsub("(\\[1234]?c&H%x+&)", "").lsub("{}", "")
                text = tagmerge("$tags{$klrs}$text").lsub("{}", "").lsub(ATAG) { duplikill(it[0]) }
            }
            Special.TURN_CLIP -> text = text.lsub("\\(i?)clip") { (k) -> if (k.isEmpty()) "\\iclip" else "\\clip" }
            Special.CLEAN -> text = cleaned(text)
            Special.SORT -> text = sorted(text)
            Special.CLIP_TO_DRAWING -> text = clipToDrawing(text)
            Special.DRAWING_TO_CLIP -> text = drawingToClip(text, style)
            Special.STRIKEOUT -> { val back = transphorm.lsub("(\\%d?%a+)[^\\]+", "%1"); text = text.lsub("\\s1") { transphorm }.lsub("\\s0") { back }; if (text != text0) text = text.lsub(ATAG) { duplikill(it[0]) } }
            Special.SHADOW_FROM_CLIP -> {
                val k = text.lgroups("\\i?clip%(m (%-?[%d%.]+) (%-?[%d%.]+) l (%-?[%d%.]+) (%-?[%d%.]+)")?.map { value(it) } ?: throw Stop(Why.NO_CLIP, z)
                var stag = text.lmatch(STAG) ?: "{}"; var sha = stag.lmatch("\\shad([%d%.]+)")?.let { value(it) }
                if (sha == null) { val sx = stag.lmatch("\\xshad%-?([%d%.]+)"); val sy = stag.lmatch("\\yshad%-?([%d%.]+)"); sha = if (sx != null && sy != null) sqrt((value(sx).pow(2) + value(sy).pow(2)) / 2) else style.shadowDepth }
                if (sha == 0.0) sha = 4.0
                val eks = k[2] - k[0]; val wai = k[3] - k[1]; val ratio = sqrt(eks * eks + wai * wai) / sqrt(2 * sha * sha); if (ratio == 0.0) throw Stop(Why.NO_CLIP, z)
                stag = stag.lsub("\\.?shad([%d%.%-]+)", "").lsub("\\i?clip%b()", "").lsub("}") { "\\xshad" + number(round(eks / ratio, 1)) + "\\yshad" + number(round(wai / ratio, 1)) + "}" }
                text = stag + text.lsub(STAG, "")
            }
            Special.CHECKERS -> {
                text = text.lsub("^({[^}]-)\\i?clip%([^%)]+%)", "%1").lsub("^({\\[^}]-)}") { it[0] + checkers() + "}" }
                if (!text.startsWith("{")) text = wrap(checkers()) + text
            }
            Special.SIZE_FROM_CLIP -> {
                val n = "%-?[%d%.]+"; val k = text.lgroups("\\i?clip%(m ($n) ($n) l ($n) ($n) ($n) ($n) ($n) ($n)")?.map { value(it) } ?: throw Stop(Why.NO_CLIP, z)
                if (text.lmatch("^{[^}]*\\t") != null) text = text.lsub(STAG) { cleantr(it[0]) }
                var startags = text.lmatch(STAG) ?: ""
                val scx = startags.lmatch("\\fscx([%d%.]+)")?.let { value(it) } ?: style.scaleX; val scy = startags.lmatch("\\fscy([%d%.]+)")?.let { value(it) } ?: style.scaleY
                fun far(a: Int) = sqrt((k[a] - k[a + 2]).pow(2) + (k[a + 1] - k[a + 3]).pow(2))
                val ratio = far(4) / far(0); if (!ratio.isFinite()) throw Stop(Why.NO_CLIP, z)
                startags = cleantr(startags.lsub("}") { "\\t(\\fscx" + number(round(scx * ratio, 2)) + "\\fscy" + number(round(scy * ratio, 2)) + ")}" })
                text = text.lsub(STAG) { startags }.lsub("\\i?clip%b()", "")
            }
            Special.BACK_AND_FORTH -> text = backAndForth(text, e, style, transphorm, ask.shift)
            Special.OVERLAPS, Special.DEPTH, Special.THREE -> {}
        }
        return text
    }

    private fun cleaned(text0: String): String {
        var text = text0.lsub("{\\\\k0}", "").lsub(">\\", "\\").lsub("{(\\[^}]-)} *\\N *{(\\[^}]-)}", "\\N{%1%2}")
        text = tagmerge(text)
        text = text.lsub("({\\[^}]-){(\\[^}]-})", "%1%2").lsub("{.-\\r", "{\\r").lsub("^{\\r([\\}])", "{%1")
        text = text.lsub("\\fad%(0,0%)", "").lsub("$ATAG$", "").lsub("^({\\[^}]-)\\frx0\\fry0", "%1")
        return text.lsub(ATAG) { (tgs) ->
            fun r(v: String) = number(round(value(v), 2))
            var t = tgs.lsub("\\+([\\}])", "%1")
                .lsub("(\\[^\\})]+)") { (a) -> if (a.lmatch("clip") == null && a.lmatch("\\fn") == null && a.lmatch("\\r") == null) a.replace(" ", "") else a }
                .lsub("(\\%a+)([%d%-]+%.%d+)") { (a, b) -> a + (if (a.lmatch("\\fn") == null) r(b) else b) }
                .lsub("(\\%a+)%(([%d%.%-]+),([%d%.%-]+)%)") { (a, b, c) -> "$a(${r(b)},${r(c)})" }
                .lsub("(\\%a+)%(([%d%.%-]+),([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)") { g -> g[0] + "(" + r(g[1]) + "," + r(g[2]) + "," + r(g[3]) + "," + r(g[4]) }
            t = cleantr(extrakill(duplikill(t))); t
        }
    }

    private fun sorted(text0: String): String {
        val text = text0.lsub("\\a6", "\\an8")
        return text.lsub(ATAG) { (block) ->
            var tags = block.lsub("{.-\\r", "{\\r"); val trnsfrm = tags.lall("\\t%b()").joinToString("") { it.first }; tags = tags.lsub("\\t%b()", ""); var ord = ""
            for (f in ORDER.lall("\\[%a%d]+")) {
                val tg = f.first
                val tag = tags.lmatch(when (tg) {
                    "\\fs" -> "(\\fs%d[^\\}]-)[\\}]"; "\\fad" -> "(\\fad%([^\\}]-)[\\}]"; "\\c" -> "(\\c&[^\\}]-)[\\}]"
                    "\\i", "\\s", "\\p", "\\b", "\\u", "\\r", "\\q" -> "($tg[^%a\\}]-)[\\}]".let { p -> if (tg == "\\r") "(\\r[^\\}]-)[\\}]" else p }
                    else -> "($tg[^\\}]-)[\\}]"
                })
                if (tag != null) { ord += tag; while (true) { val (n, c) = tags.lsubn(esc(tag) + "([\\}])", "%1"); tags = n; if (c == 0) break } }
            }
            if (tags != "{}") ord += tags.lmatch("{(.-)}") ?: ""
            "{$ord$trnsfrm}"
        }
    }

    private fun clipToDrawing(text0: String): String {
        // a rectangle is drawn by its corners first
        var text = text0.lsub("\\(i?)clip%(([%d%.%-]+),([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)%)") { (i, a, b, c, d) ->
            val x1 = whole(a); val y1 = whole(b); val x2 = whole(c); val y2 = whole(d); "\\${i}clip(m $x1 $y1 l $x2 $y1 $x2 $y2 $x1 $y2)"
        }
        if (text.lmatch("\\i?clip%(m [%d%a%s%-%.]+") == null) return text0
        text = text.lsub("^({\\[^}]-}).*", "%1").lsub("^({[^}]*)\\i?clip%(m(.-)%)([^}]*)}", "%1%3\\p1}m%2")
        val at = text.lgroups("\\pos%(([%d%.%-]+),([%d%.%-]+)") ?: text.lgroups("\\move%(([%d%.%-]+),([%d%.%-]+)")
        if (at != null) {
            val xx = round(value(at[0])); val yy = round(value(at[1])); val c = text.lmatch("}m ([%d%a%s%-%.]+)") ?: ""
            text = text.replace(c, c.lsub("([%d%.%-]+)%s([%d%.%-]+)") { (a, b) -> number(value(a) - xx) + " " + number(value(b) - yy) })
        } else text = text.lsub("^{", "{\\pos(0,0)")
        return text.lsub("\\fsc[xy][%d%.]+", "").lsub("\\f[ar][xyz][^\\}]*", "").lsub("\\p1", "\\fscx100\\fscy100%1").lsub("\\an%d", "").lsub("^{", "{\\an7")
    }

    private fun drawingToClip(text0: String, style: AssStyle): String {
        var text = text0; if (text.lmatch("\\p1") == null) return text
        val draw = text.lmatch("}m ([^{]+)") ?: return text
        text.lmatch("^{[^}]-\\frz([-%d.]+)")?.let { text = frzRedraw(text, value(it), draw, style) }
        text = text.lsub("^({[^}]*)\\p1([^}]-})(m [^{]*)", "%1\\clip(%3)%2")
        val scx = text.lmatch("\\fscx([%d%.]+)")?.let { value(it) } ?: 100.0; val scy = text.lmatch("\\fscy([%d%.]+)")?.let { value(it) } ?: 100.0
        val at = text.lgroups("\\pos%(([%d%.%-]+),([%d%.%-]+)") ?: text.lgroups("\\move%(([%d%.%-]+),([%d%.%-]+)")
        if (at != null) {
            val xx = round(value(at[0])); val yy = round(value(at[1])); val c = text.lmatch("\\clip%(m ([^%)]+)%)") ?: return text0
            text = text.replace(c, c.lsub("([%d%.%-]+) ([%d%.%-]+)") { (a, b) -> number(round(value(a) * scx / 100 + xx)) + " " + number(round(value(b) * scy / 100 + yy)) })
        } else text = text.lsub("^{", "{\\pos(0,0)")
        return text
    }

    /** A drawing that is turned, drawn as it is seen, from its top left corner. */
    private fun frzRedraw(t0: String, rota: Double, draw: String, style: AssStyle): String {
        var t = t0; val align = t.lmatch("\\an(%d)")?.toInt() ?: style.alignment; var draw1 = draw
        if (align != 7) {
            val p = draw.lall("([-%d.]+) ([-%d.]+)").map { value(it.groups[0]) to value(it.groups[1]) }.toList(); if (p.isEmpty()) return t
            val width = maxOf(0.0, p.maxOf { it.first }) - p.minOf { it.first }; val height = maxOf(0.0, p.maxOf { it.second }) - p.minOf { it.second }
            val addx = when (align % 3) { 2 -> width / 2; 0 -> width; else -> 0.0 }; val addy = when ((align + 2) / 3) { 2 -> height / 2; 1 -> height; else -> 0.0 }
            draw1 = draw.lsub("([-%d.]+) ([-%d.]+)") { (a, b) -> number(value(a) - addx) + " " + number(value(b) - addy) }
            val (n, c) = t.lsubn("\\an%d", "\\an7"); t = if (c == 0) n.lsub("^{", "{\\an7") else n
        }
        val r = Math.toRadians(rota)
        val draw2 = draw1.lsub("([-%d.]+) ([-%d.]+)") { (a, b) ->
            val x = value(a); val y = value(b); number(round(x * Math.cos(r) + y * Math.sin(r))) + " " + number(round(y * Math.cos(r) - x * Math.sin(r)))
        }
        return t.replace(draw, draw2).lsub("\\frz[-%d.]+", "")
    }

    /** The room between the letters and their shadow filled with it, layer by layer. */
    private fun depth(e: SubEntry): List<SubEntry>? {
        var text = e.text.lsub("\\1c", "\\c")
        if (text.lmatch("\\[xy]shad") == null) {
            val (t, c) = text.lsubn("\\shad([%d.]+)", "\\xshad%1\\yshad%1"); text = t
            if (c == 0) { val s = number(styles(e).shadowDepth); text = "{\\xshad$s\\yshad$s}$text".lsub("^({.*)}{", "%1") }
        }
        val x = text.lmatch("^{[^}]-\\xshad([%d%.%-]+)")?.let { value(it) } ?: 0.0; val y = text.lmatch("^{[^}]-\\yshad([%d%.%-]+)")?.let { value(it) } ?: 0.0
        val lay = floor(maxOf(abs(x), abs(y))).toInt(); if (lay < 1) return null
        var under = text.lsub("^({\\[^}]-)}", "%1\\3a&HFF&}").lsub("\\3a&H%x%x&([^}]-)(\\3a&H%x%x&)", "%1%2")
        under = addtag3("\\1a&HFE&", under)
        fun cut(d: Double) = number(d).lsub("([%d%-]+%.%d%d)%d+", "%1")
        val base = e.info?.layer ?: 0
        return (lay downTo 1).map { l ->
            val f = l.toDouble() / lay
            val t = (if (l == 1) text else under).lsub("\\xshad([%d%.%-]+)") { "\\xshad" + cut(f * value(it[0])) }.lsub("\\yshad([%d%.%-]+)") { "\\yshad" + cut(f * value(it[0])) }
            e.copy(text = t, info = (e.info ?: CueInfo()).copy(layer = base + lay - l))
        }.reversed()
    }

    private fun three(e: SubEntry, ask: Ask): List<SubEntry>? {
        val a = ask.t1.coerceAtLeast(0.0).toLong(); val b = ask.t2.coerceAtLeast(0.0).toLong(); if (a + b >= e.endMs - e.startMs) return null
        fun part(n: Int, from: Long, to: Long) = e.copy(startMs = from, endMs = to, info = (e.info ?: CueInfo()).let { it.copy(effect = (it.effect ?: "") + " pt.$n") })
        return listOfNotNull(if (a > 0) part(1, e.startMs, e.startMs + a) else null, part(2, e.startMs + a, e.endMs - b), if (b > 0) part(3, e.endMs - b, e.endMs) else null)
    }

    /** From what the line is to the tags chosen and back again, [int] ms each way, for as long as it is there. */
    private fun backAndForth(text0: String, e: SubEntry, style: AssStyle, transphorm: String, int: Double): String {
        var text = text0
        if (text.lmatch("^{[^}]*\\t") != null) text = text.lsub(STAG) { cleantr(it[0]) }
        val startags = text.lmatch(STAG) ?: ""; var tags1 = ""
        for (f in transphorm.lall("\\[1234]?%a+")) {
            val tg = f.first
            if (startags.lmatch("$tg[%d%-&%(]") == null) {
                val v = if (tg == "\\clip" || tg == "\\iclip") "(0,0,$wide,$high)" else styled(tg, style)
                tags1 += tg + v; text = text.lsub("^({\\[^}]-)}") { it[0] + tg + v + "}" }
            } else tags1 += tg + (startags.lmatch("$tg([^\\}]+)") ?: "")
        }
        val dur = (e.endMs - e.startMs).toDouble(); val count = ceil(dur / int).toInt(); var tin = 0.0; var t = 1
        if (count > MOST) throw Stop(Why.TOO_LONG)
        if (text.lmatch("^{\\") == null) text = "{\\}$text"
        while (t <= ceil(count / 2.0)) {
            fun go(a: Double, tags: String) { text = text.lsub("^({\\[^}]*)}") { it[0] + "\\t(" + number(a) + "," + number(a + int) + "," + tags + ")}" } }
            go(tin, transphorm); if (tin + int < dur) go(tin + int, tags1)
            tin += int + int; t++
        }
        return text.lsub("\\([\\}])", "%1")
    }

    /** The lines that begin before one of those before them is over. */
    private fun overlaps(all: List<SubEntry>): List<Int> {
        val out = ArrayList<Int>(); var end = 0L
        for (k in all.indices.filter { all[it].info?.isComment != true }.sortedBy { all[it].startMs }) if (all[k].startMs >= end) end = all[k].endMs else out += k
        return out.sorted()
    }

    // ================================================================================ its own small tools

    private fun meant(e: SubEntry, ask: Ask) = ask.only.takes(e, e.info?.extra ?: styles(e).name)

    private fun byLine(tags: String, more: Double): String = tags.lsub("\\(%a%a+)([%d%.%-]+)") { (t, v) ->
        if (t == "an" || t == "fn") null else { var nv = round(value(v) + more, 2); if (nv < 0 && t in NEVER_LESS) nv = 0.0; "\\" + t + number(nv) }
    }

    /** What a line of this style has for a tag that it does not name itself («tag2style»). */
    private fun styled(tg: String, s: AssStyle): String = when (tg) {
        "\\fs" -> number(s.size); "\\fsp" -> number(s.spacing); "\\fscx" -> number(s.scaleX); "\\fscy" -> number(s.scaleY); "\\frz", "\\fr" -> number(s.angle)
        "\\bord", "\\xbord", "\\ybord" -> number(s.outlineWidth.coerceAtLeast(0.0)); "\\shad", "\\xshad", "\\yshad" -> number(s.shadowDepth.coerceAtLeast(0.0))
        "\\c", "\\1c" -> AssColor.tag(s.primary); "\\2c" -> AssColor.tag(s.secondary); "\\3c" -> AssColor.tag(s.outline); "\\4c" -> AssColor.tag(s.shadow)
        "\\1a" -> AssColor.alphaTag(AssColor.alpha(s.primary)); "\\2a" -> AssColor.alphaTag(AssColor.alpha(s.secondary)); "\\3a" -> AssColor.alphaTag(AssColor.alpha(s.outline)); "\\4a" -> AssColor.alphaTag(AssColor.alpha(s.shadow))
        "\\alpha" -> "&H00&"
        else -> "0"
    }

    /** Where a line stands that does not say so, by its margins and its alignment. */
    private fun getpos(e: SubEntry, s: AssStyle, tags: String): String {
        fun own(m: String?, or: Int) = m?.toIntOrNull()?.takeIf { it > 0 } ?: or
        val left = own(e.info?.marginL, s.marginL); val right = own(e.info?.marginR, s.marginR); val vert = own(e.info?.marginV, s.marginV); val n = tags.lmatch("\\an(%d)")?.toInt() ?: s.alignment
        val x = when (n % 3) { 1 -> left.toDouble(); 0 -> (wide - right).toDouble(); else -> wide / 2.0 }; val y = when ((n + 2) / 3) { 3 -> vert.toDouble(); 1 -> (high - vert).toDouble(); else -> high / 2.0 }
        val t = if (tags.lmatch("^{\\") == null) "{\\rel}$tags" else tags
        return t.lsub("^({\\[^}]-)}") { it[0] + "\\pos(" + number(x) + "," + number(y) + ")}" }.lsub("\\rel", "")
    }

    companion object {
        /** The tags with a number, in the order HYDRA writes them. */
        val VALUES = listOf("blur", "be", "bord", "shad", "fs", "fsp", "fscx", "fscy", "xbord", "ybord", "xshad", "yshad", "frz", "frx", "fry", "fax", "fay")
        /** The marks of the places {•} and {~}, which HYDRA's two shifters take along a line. */
        const val BELL = "{•}"
        const val WAVE = "{~}"
        /** How many of the letters [nobrea] gives are before [mark]; null: it is not in [text]. */
        fun markAt(text: String, mark: String): Int? = text.indexOf(mark).takeIf { it >= 0 }?.let { nobrea(text.substring(0, it)).length }
        /** [text] with [mark] before its letter [k] and after the tags there, and nowhere else. */
        fun marked(text: String, mark: String, k: Int): String {
            val t = text.replace(mark, ""); var i = 0; var n = 0
            while (i < t.length) {
                val end = if (t[i] == '{') t.indexOf('}', i) else -1
                if (end > 0) i = end + 1 else { if (n >= k) break; n++; i++ }
            }
            return t.substring(0, i) + mark + t.substring(i)
        }
        private val NEVER_LESS = setOf("bord", "shad", "xbord", "ybord", "fs", "blur", "be", "fscx", "fscy")
        private const val ORDER = "\\r\\fad\\fade\\an\\q\\blur\\be\\bord\\xbord\\ybord\\shad\\xshad\\yshad\\fn\\fs\\fsp\\fscx\\fscy\\frx\\fry\\frz\\fax\\fay\\c\\2c\\3c\\4c\\alpha\\1a\\2a\\3a\\4a\\pos\\move\\org\\clip\\iclip\\b\\i\\u\\s\\p"
        private const val ATAG = "{[*>]?\\[^}]-}"
        private const val STAG = "^{>?\\[^}]-}"
        /** So many stripes, or changes, in one line and no more: a hand's slip is not to fill the file. */
        const val MOST = 1500

        private fun esc(t: String) = LuaPattern.plain(t)
        private fun wrap(t: String) = "{$t}"
        internal fun round(n: Double, dec: Int = 0): Double { val k = 10.0.pow(dec); return floor(n * k + 0.5) / k }
        private fun value(t: String): Double = t.trim().toDoubleOrNull() ?: 0.0
        private fun whole(t: String): Int = round(value(t)).toInt()
        /** A number as Lua writes it, 14 figures at the most. */
        internal fun number(d: Double): String {
            if (!d.isFinite() || d == 0.0) return "0"
            if (d == Math.rint(d) && abs(d) < 1e15) return d.toLong().toString()
            return BigDecimal(d).round(MathContext(14, RoundingMode.HALF_EVEN)).stripTrailingZeros().toPlainString()
        }

        private fun tagmerge(t0: String): String { var t = t0; while (true) { val (n, r) = t.lsubn("({\\[^}]-)}{(\\[^}]-})", "%1%2"); t = n; if (r == 0) return t } }
        private fun detra(t: String) = t.lsub("\\t%b()", "")
        private fun nobra(t: String) = t.lsub("%b{}", "")
        internal fun nobrea(t: String) = t.lsub("%b{}", "").lsub("\\[Nh]", "")
        private fun nobrea1(t: String) = t.lsub("%b{}", "").lsub(" *\\[Nh] *", " ")
        /** The transforms out of the way of what looks for tags, and back again; «\1c» as «\c». */
        private fun held(t: String) = t.lsub("\\t(%b())") { "\\tra" + it[0].replace('\\', '/') }.lsub("\\1c", "\\c")
        private fun freed(t: String) = t.lsub("\\tra(%b())") { "\\t" + it[0].replace('/', '\\') }
        private fun breaksOut(t0: String): String { var t = t0; while (true) { val (n, r) = t.lsubn("{([^}]-)(\\[Nh])([^}]-)}", "%2{%1%3}"); t = n; if (r == 0) return t } }

        /** The letters of a text one by one, each with the marks that belong to it (tashkeel, a joiner). */
        internal fun lettersOf(t: String): List<String> {
            val out = ArrayList<String>(); var i = 0; var before = ""
            while (i < t.length) {
                val c = t.codePointAt(i); val s = t.substring(i, i + Character.charCount(c)); i += s.length
                when (Character.getType(c).toByte()) {
                    Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> if (out.isEmpty()) before += s else out[out.lastIndex] += s
                    // (what sets a direction goes with the letter after it; what ends it, and a joiner, with the one before)
                    Character.FORMAT -> if (out.isEmpty() || c in 0x202A..0x202B || c in 0x202D..0x202E || c in 0x2066..0x2068) before += s else out[out.lastIndex] += s
                    else -> { out += before + s; before = "" }
                }
            }
            if (before.isNotEmpty()) if (out.isEmpty()) out += before else out[out.lastIndex] += before
            return out
        }

        /** The letters of [text] and its tags, with those that [orig] — the same letters — has between them, each at its own place («textmod»). */
        private fun textmod(orig0: String, text0: String): String {
            if (text0.isEmpty()) return orig0
            class Tag(val at: Int, val tag: String)
            val tg = ArrayList<Tag>(); var text = tagmerge(text0.lsub("{\\\\k0}", "")); val vis = nobra(text)
            val stags = text.lmatch(STAG) ?: ""; text = text.lsub(STAG, "").lsub("{[^\\}]-}", "")
            val orig = orig0.lsub("{([^\\}]+)}", "{\\\\%1|||}")
            for (t in listOf(orig, text)) { var count = 0; for (f in t.lall("([^{]-){(%*?)(\\[^}]-)}")) { val (chars, star, tak) = f.groups; count += chars.length; tg += Tag(count, star + tak) } }
            val at = tg.groupBy { it.at }; val line = StringBuilder()
            // (3.0.63: a comment before the first letter stays)
            at[0]?.filter { it.tag.endsWith("|||") }?.let { l -> if (l.isNotEmpty()) line.append(l.joinToString("", "{", "}") { it.tag }) }
            for (i in vis.indices) { line.append(vis[i]); at[i + 1]?.let { l -> line.append(l.joinToString("", "{", "}") { it.tag }) } }
            return (stags + line.toString().lsub("(|||)(\\\\)", "%1}{%2").lsub("({[^}]-)\\\\([^\\}]-)|||", "{%2}%1")).lsub("{}", "")
        }

        private fun bolts(text: String, type: String, styled: Boolean): String {
            fun turned(t: String) = t.lsub("$type([01])") { type + (1 - it[0].toInt()) }
            if (text.lmatch("^{[^}]-$type[01]") != null) return turned(text)
            val v = text.lmatch("$type([01])") ?: if (styled) "0" else "1"
            return turned(text).lsub("^({\\[^}]*)}") { it[0] + type + v + "}" }
        }

        /** [tg] into the first tags of [text0], in place of the one there is. */
        private fun addtag3(tg: String, text0: String): String {
            var txt = text0; val noTf = detra(txt)
            var tgt = tg.lmatch("(\\%d?%a+)[%d%-&]"); var v = "[%d%-&]"
            if (tgt == null) { tgt = tg.lmatch("(\\%d?%a+)%b()"); v = "%b()" }
            if (tgt == null) { tgt = tg.lmatch("\\fn"); v = "" }
            if (tgt == null) tgt = tg.lmatch("\\%d?%a+") ?: return txt
            if (tgt.lmatch("clip") != null) {
                val (n, r) = txt.lsubn("^({[^}]-)\\i?clip%b()", "%1$tg")
                txt = if (r == 0) txt.lsub("^({\\[^}]-)}") { it[0] + tg + "}" } else n
            } else if (noTf.lmatch("^({[^}]-)$tgt$v") != null) txt = txt.lsub("^({[^}]-)$tgt$v[^\\}]*") { it[0] + tg }
            else if (txt.lmatch("^{\\") == null) txt = "{$tg}$txt"
            else if (txt.lmatch("^{[^}]-\\t") != null) txt = txt.lsub("^({[^}]-)\\t") { it[0] + tg + "\\t" }
            else txt = txt.lsub("^({\\[^}]-)}") { it[0] + tg + "}" }
            return txt
        }

        /** Of a tag that a block has twice, the last. */
        private fun duplikill(tags: String): String {
            var t = tags.lsub("\\t%b()") { null }.let { s -> LuaPattern.of("\\t%b()").replace(s) { f -> s.substring(f.from, f.end).replace('\\', '|') }.first }
            fun over(p: String, r: String) { while (true) { val (n, c) = t.lsubn(p, r); t = n; if (c == 0) return } }
            for (tag in TAGS1) { over("|$tag[%d%.%-]+([^}]-)(\\$tag[%d%.%-]+)", "%1%2"); over("\\$tag[%d%.%-]+([^}]-)(\\$tag[%d%.%-]+)", "%2%1") }
            t = t.lsub("\\1c&", "\\c&")
            for (tag in TAGS2) { over("|$tag&H%x+&([^}]-)(\\$tag&H%x+&)", "%1%2"); over("\\$tag&H%x+&([^}]-)(\\$tag&H%x+&)", "%2%1") }
            over("\\fn[^\\}]+([^}]-)(\\fn[^\\}]+)", "%2%1"); over("(\\[ibusq])%d(.-)(%1%d)", "%2%3"); over("(\\an)%d(.-)(%1%d)", "%3%2")
            t = t.lsub("(|i?clip%(%A-%))(.-)(\\i?clip%(%A-%))", "%2%3").lsub("(\\i?clip%b())(.-)(\\i?clip%b())") { (a, b, c) -> if (('m' in a) == ('m' in c)) b + c else a + b + c }
            return t.replace('|', '\\').lsub("\\t%([^\\%)]-%)", "")
        }

        private fun extrakill(text0: String): String {
            var text = text0
            fun over(p: String) { while (true) { val (n, c) = text.lsubn(p, "%1%2"); text = n; if (c == 0) return } }
            for (tag in listOf("pos", "move", "org", "fad")) over("(\\$tag[^\\}]+)([^}]-)(\\$tag[^\\}]+)")
            over("(\\pos[^\\}]+)([^}]-)(\\move[^\\}]+)"); over("(\\move[^\\}]+)([^}]-)(\\pos[^\\}]+)")
            return text
        }

        /** The transforms at the end of their block, those over the whole of the line's time as one. */
        private fun cleantr(tags: String): String {
            var trnsfrm = ""; var zerotf = ""
            for (f in tags.lall("\\t%b()")) { val t = f.first; if (t.lmatch("\\t%(\\") != null) zerotf += t.lmatch("\\t%((.*)%)$") ?: "" else trnsfrm += t }
            return tags.lsub("\\t%b()", "").lsub("^({[^}]*)}") { it[0] + "\\t($zerotf)$trnsfrm}" }.lsub("\\t%(%)", "")
        }

        private fun half(turn: Double): Double = if (turn > 180) turn - 360 else turn

        private fun hex(t: String): Int = t.lmatch("(%x%x)")?.toInt(16) ?: 0
        private fun hexes(a: String, b: String, k: Double): String = AssColor.alphaTag(round(k * (hex(b) - hex(a)) + hex(a)).toInt())
        private fun three(t: String): IntArray? = t.lgroups("(%x%x)(%x%x)(%x%x)")?.let { g -> IntArray(3) { g[it].toInt(16) } }
        private fun color(a: String, b: String, k: Double): String {
            val x = three(a) ?: return b; val y = three(b) ?: return b
            return "&H" + (0..2).joinToString("") { "%02X".format(java.util.Locale.ROOT, round(k * (y[it] - x[it]) + x[it]).toInt().coerceIn(0, 255)) } + "&"
        }

        /** From colour to colour by hue, saturation and lightness; [short]: the shorter way round the hues. */
        private fun byHue(a: String, b: String, total: Int, l: Int, short: Boolean): String {
            val x = three(a) ?: return b; val y = three(b) ?: return b; val p = hsl(x[2], x[1], x[0]); val q = hsl(y[2], y[1], y[0])
            if (short) { if (q[0] > p[0] && q[0] - p[0] > 0.5) p[0] += 1.0; if (q[0] < p[0] && p[0] - q[0] > 0.5) q[0] += 1.0 }
            val c = rgb(DoubleArray(3) { if (total <= 1) p[it] else p[it] + (q[it] - p[it]) / (total - 1) * (l - 1) })
            return "&H%02X%02X%02X&".format(java.util.Locale.ROOT, c[2], c[1], c[0])
        }

        private fun hsl(r: Int, g: Int, b: Int): DoubleArray {
            val x = r / 255.0; val y = g / 255.0; val z = b / 255.0; val min = minOf(x, y, z); val max = maxOf(x, y, z); val d = max - min; val l = (max + min) / 2
            if (d == 0.0) return doubleArrayOf(0.0, 0.0, l)
            val s = if (l < 0.5) d / (max + min) else d / (2 - max - min); fun part(c: Double) = ((max - c) / 6 + d / 2) / d
            var h = if (x == max) part(z) - part(y) else if (y == max) 1.0 / 3 + part(x) - part(z) else 2.0 / 3 + part(y) - part(x)
            if (h < 0) h += 1; if (h > 1) h -= 1
            return doubleArrayOf(h, s, l)
        }

        private fun rgb(c: DoubleArray): IntArray {
            val (h, s, l) = c; if (s == 0.0) return IntArray(3) { round(l * 255).toInt().coerceIn(0, 255) }
            val v2 = if (l < 0.5) l * (1 + s) else l + s - s * l; val v1 = 2 * l - v2
            fun of(h0: Double): Int {
                var v = h0; if (v < 0) v += 1; if (v > 1) v -= 1
                return round(255 * (if (6 * v < 1) v1 + (v2 - v1) * 6 * v else if (2 * v < 1) v2 else if (3 * v < 2) v1 + (v2 - v1) * (2.0 / 3 - v) * 6 else v1)).toInt().coerceIn(0, 255)
            }
            return intArrayOf(of(h + 1.0 / 3), of(h), of(h - 1.0 / 3))
        }

        /** The squares of a chequerboard, 40 points each, twelve by six pairs, as HYDRA has them. */
        private fun checkers(): String = buildString {
            append("\\clip(")
            for (r in 0 until 6) for (c in 0 until 12) {
                val x = 100 + 80 * c; val y = 100 + 80 * r; if (length > 6) append(' ')
                append("m $x $y l ${x + 40} $y l ${x + 40} ${y + 80} l ${x + 80} ${y + 80} l ${x + 80} ${y + 40} l $x ${y + 40}")
            }
            append(')')
        }

        private val TAGS1 = listOf("blur", "be", "bord", "shad", "xbord", "xshad", "ybord", "yshad", "fs", "fsp", "fscx", "fscy", "frz", "frx", "fry", "fax", "fay")
        private val TAGS2 = listOf("c", "2c", "3c", "4c", "1a", "2a", "3a", "4a", "alpha")
    }
}
